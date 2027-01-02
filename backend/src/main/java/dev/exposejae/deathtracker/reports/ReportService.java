package dev.exposejae.deathtracker.reports;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import dev.exposejae.deathtracker.config.CacheConfig;
import dev.exposejae.deathtracker.wcl.WarcraftLogsApiException;
import dev.exposejae.deathtracker.wcl.WarcraftLogsClient;
import dev.exposejae.deathtracker.wcl.WclModel;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

/**
 * The one place that decides whether to call Warcraft Logs, read the database or use the in-memory cache.
 * <ol>
 *   <li>The character's report list (cheap query) is cached in memory for a few minutes. A cached list is
 *       reused for any smaller request: asking for 10 reports after 25 just slices the cached list.</li>
 *   <li>Report details (fights, players) and fight deaths never change once uploaded, so they are stored in
 *       the database and only fetched for reports we have never seen (or that grew since, see
 *       {@link ReportStore}).</li>
 *   <li>Whatever is missing is fetched in batches: several reports per request, several fights per request.</li>
 * </ol>
 */
@Service
public class ReportService {

    /** Reports per {@code ReportDetails} request. */
    static final int REPORTS_PER_REQUEST = 10;
    /** Fights per {@code FightDeaths} request (each fight adds two aliased fields to the query). */
    static final int FIGHTS_PER_REQUEST = 10;

    private final WarcraftLogsClient client;
    private final ReportStore store;
    private final CacheManager cacheManager;

    public ReportService(WarcraftLogsClient client, ReportStore store, CacheManager cacheManager) {
        this.client = client;
        this.store = store;
        this.cacheManager = cacheManager;
    }

    /** The character's {@code count} most recent reports with their fights and players, newest first. */
    public List<WclModel.Report> recentReports(String name, String realmSlug, String region, int count) {
        ReportList list = reportList(name, realmSlug, region, count, null);
        return details(list.reports().subList(0, Math.min(count, list.reports().size())));
    }

    /**
     * Reports of one season: scans the report list until {@code maxReports}, the season start or the end of the
     * list, then loads only the reports of that season's zone.
     *
     * @param since epoch millis of the season start, or null to rely on {@code maxReports} only
     */
    public SeasonReports seasonReports(String name, String realmSlug, String region, int zoneId, int maxReports,
                                       Long since) {
        ReportList list = reportList(name, realmSlug, region, maxReports, since);
        List<WclModel.ReportSummary> scanned = list.reports().stream()
                .limit(maxReports)
                .filter(summary -> since == null || summary.startTime() == null || summary.startTime() >= since)
                .toList();
        // Reports without a zone have no ranked fights, reports of another zone (raids, older seasons) are skipped.
        List<WclModel.ReportSummary> inSeason = scanned.stream()
                .filter(summary -> summary.zone() != null && summary.zone().id() == zoneId)
                .toList();
        boolean truncated = !list.covers(Integer.MAX_VALUE, since) && scanned.size() >= maxReports;
        return new SeasonReports(details(inSeason), scanned.size(), truncated);
    }

    /** Deaths and tanks of the given fights of one report, keyed by fight id. */
    public Map<Integer, WclModel.FightDeaths> fightDeaths(WclModel.Report report, Collection<Integer> fightIds) {
        if (fightIds.isEmpty()) {
            return Map.of();
        }
        long endTime = report.endTime() == null ? -1 : report.endTime();
        Map<Integer, WclModel.FightDeaths> result = new HashMap<>(store.findFightDeaths(report.code(), endTime, fightIds));
        List<Integer> missing = fightIds.stream().filter(id -> !result.containsKey(id)).distinct().toList();

        for (List<Integer> chunk : chunks(missing, FIGHTS_PER_REQUEST)) {
            Map<Integer, WclModel.FightDeaths> fetched = new HashMap<>(client.fightDeaths(report.code(), chunk));
            chunk.forEach(id -> fetched.putIfAbsent(id, new WclModel.FightDeaths(List.of(), Set.of())));
            if (report.endTime() != null) {
                store.saveFightDeaths(report.code(), endTime, fetched);
            }
            result.putAll(fetched);
        }
        return result;
    }

    private ReportList reportList(String name, String realmSlug, String region, int count, Long since) {
        Cache cache = Objects.requireNonNull(cacheManager.getCache(CacheConfig.REPORT_LISTS));
        String key = name + "|" + realmSlug + "|" + region;
        ReportList cached = cache.get(key, ReportList.class);
        if (cached != null && cached.covers(count, since)) {
            return cached;
        }
        ReportList fresh = fetchReportList(name, realmSlug, region, count, since);
        cache.put(key, fresh);
        return fresh;
    }

    /** Pages through {@code recentReports} until we have enough (at most 100 per page). */
    private ReportList fetchReportList(String name, String realmSlug, String region, int count, Long since) {
        int pageSize = Math.min(count, WarcraftLogsClient.MAX_PAGE_SIZE);
        List<WclModel.ReportSummary> reports = new ArrayList<>();
        ReportList list = new ReportList(List.of(), false);
        for (int page = 1; !list.covers(count, since); page++) {
            WclModel.ReportPage reportPage = client.recentReports(name, realmSlug, region, pageSize, page);
            reports.addAll(reportPage.data());
            boolean complete = !reportPage.hasMorePages() || reportPage.data().isEmpty();
            list = new ReportList(List.copyOf(reports), complete);
        }
        return list;
    }

    /** Full reports for the given summaries, from the database when we have this exact version, else fetched. */
    private List<WclModel.Report> details(List<WclModel.ReportSummary> summaries) {
        Set<String> codes = new LinkedHashSet<>(summaries.stream().map(WclModel.ReportSummary::code).toList());
        Map<String, WclModel.Report> known = new HashMap<>(store.findReports(codes));
        List<String> missing = summaries.stream()
                .filter(summary -> {
                    WclModel.Report stored = known.get(summary.code());
                    return stored == null || !Objects.equals(stored.endTime(), summary.endTime());
                })
                .map(WclModel.ReportSummary::code)
                .distinct()
                .toList();

        // Batches are independent HTTP calls: run them concurrently on virtual threads.
        List<Callable<List<WclModel.Report>>> batches = chunks(missing, REPORTS_PER_REQUEST).stream()
                .<Callable<List<WclModel.Report>>>map(chunk -> () -> client.reports(chunk))
                .toList();
        for (List<WclModel.Report> fetched : inParallel(batches)) {
            for (WclModel.Report report : fetched) {
                store.saveReport(report);
                known.put(report.code(), report);
            }
        }
        return codes.stream().map(known::get).filter(Objects::nonNull).toList();
    }

    /** Runs the tasks concurrently on virtual threads and returns their results in order. */
    public static <T> List<T> inParallel(List<? extends Callable<T>> tasks) {
        if (tasks.size() <= 1) {
            return tasks.stream().map(ReportService::call).toList();
        }
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<T>> futures = tasks.stream().map(executor::submit).toList();
            return futures.stream().map(ReportService::await).toList();
        }
    }

    static <T> List<List<T>> chunks(List<T> list, int size) {
        List<List<T>> chunks = new ArrayList<>();
        for (int i = 0; i < list.size(); i += size) {
            chunks.add(list.subList(i, Math.min(list.size(), i + size)));
        }
        return chunks;
    }

    private static <T> T call(Callable<T> task) {
        try {
            return task.call();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new WarcraftLogsApiException("Warcraft Logs request failed", e);
        }
    }

    private static <T> T await(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new WarcraftLogsApiException("Interrupted while calling Warcraft Logs", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new WarcraftLogsApiException("Warcraft Logs request failed", e.getCause());
        }
    }

    /**
     * A prefix of the character's report list, newest first.
     *
     * @param complete true when Warcraft Logs has no more pages, i.e. this is the whole list
     */
    record ReportList(List<WclModel.ReportSummary> reports, boolean complete) {

        /** Whether this list can answer a request for {@code count} reports (or back to {@code since}). */
        boolean covers(int count, Long since) {
            if (complete || reports.size() >= count) {
                return true;
            }
            if (since == null || reports.isEmpty()) {
                return false;
            }
            Long oldest = reports.getLast().startTime();
            return oldest != null && oldest < since;
        }
    }

    /**
     * @param reports        the season's reports, with details
     * @param reportsScanned how many recent reports were looked at
     * @param truncated      true when {@code maxReports} stopped the scan before the start of the season
     */
    public record SeasonReports(List<WclModel.Report> reports, int reportsScanned, boolean truncated) {
    }
}
