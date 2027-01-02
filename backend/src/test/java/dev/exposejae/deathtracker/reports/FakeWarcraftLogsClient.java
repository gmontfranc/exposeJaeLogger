package dev.exposejae.deathtracker.reports;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.exposejae.deathtracker.wcl.CharacterNotFoundException;
import dev.exposejae.deathtracker.wcl.WarcraftLogsClient;
import dev.exposejae.deathtracker.wcl.WclModel;

/** In-memory Warcraft Logs for unit tests, recording every call so tests can assert on batching and caching. */
public class FakeWarcraftLogsClient implements WarcraftLogsClient {

    public final List<WclModel.Report> reports = new ArrayList<>();
    public final Map<String, WclModel.FightDeaths> deaths = new HashMap<>();
    public final List<WclModel.Zone> zones = new ArrayList<>();
    public boolean notFound;
    /** When set, every call throws it (e.g. a rate-limit error). */
    public RuntimeException failure;
    public WclModel.RateLimitData rateLimit;

    public final List<String> listCalls = new ArrayList<>();
    public final List<List<String>> reportCalls = new ArrayList<>();
    public final List<List<Integer>> deathCalls = new ArrayList<>();

    public void addDeaths(String code, int fightId, WclModel.FightDeaths fightDeaths) {
        deaths.put(code + "#" + fightId, fightDeaths);
    }

    @Override
    public synchronized WclModel.ReportPage recentReports(String name, String realmSlug, String region, int limit, int page) {
        listCalls.add("limit=" + limit + ",page=" + page);
        failIfRequested();
        if (notFound) {
            throw new CharacterNotFoundException(name, realmSlug, region);
        }
        int from = Math.min(reports.size(), (page - 1) * limit);
        int to = Math.min(reports.size(), page * limit);
        List<WclModel.ReportSummary> data = reports.subList(from, to).stream()
                .map(report -> new WclModel.ReportSummary(report.code(), report.startTime(), report.endTime(), report.zone()))
                .toList();
        return new WclModel.ReportPage(data, to < reports.size());
    }

    @Override
    public synchronized List<WclModel.Report> reports(List<String> codes) {
        reportCalls.add(List.copyOf(codes));
        failIfRequested();
        return reports.stream().filter(report -> codes.contains(report.code())).toList();
    }

    @Override
    public synchronized Map<Integer, WclModel.FightDeaths> fightDeaths(String reportCode, List<Integer> fightIds) {
        deathCalls.add(List.copyOf(fightIds));
        failIfRequested();
        Map<Integer, WclModel.FightDeaths> result = new HashMap<>();
        fightIds.forEach(id -> {
            WclModel.FightDeaths fightDeaths = deaths.get(reportCode + "#" + id);
            if (fightDeaths != null) {
                result.put(id, fightDeaths);
            }
        });
        return result;
    }

    @Override
    public List<WclModel.Zone> zones() {
        failIfRequested();
        return zones;
    }

    @Override
    public WclModel.RateLimitData rateLimit() {
        failIfRequested();
        return rateLimit;
    }

    public int totalCalls() {
        return listCalls.size() + reportCalls.size() + deathCalls.size();
    }

    private void failIfRequested() {
        if (failure != null) {
            throw failure;
        }
    }
}
