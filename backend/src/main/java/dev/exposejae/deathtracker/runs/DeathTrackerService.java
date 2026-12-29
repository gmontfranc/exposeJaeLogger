package dev.exposejae.deathtracker.runs;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import dev.exposejae.deathtracker.wcl.WarcraftLogsApiException;
import dev.exposejae.deathtracker.wcl.WarcraftLogsClient;
import dev.exposejae.deathtracker.wcl.WclModel;
import org.springframework.stereotype.Service;

/**
 * Port of the original Python script: find the character's recent M+ runs and their deaths.
 */
@Service
public class DeathTrackerService {

    static final String REPORT_URL = "https://www.warcraftlogs.com/reports/%s?fight=%d";
    static final String UNKNOWN_ABILITY = "unknown";

    private final WarcraftLogsClient client;

    public DeathTrackerService(WarcraftLogsClient client) {
        this.client = client;
    }

    public RunsResponse findRuns(String name, String realmSlug, String region, int minKeyLevel, int limit) {
        String normalizedName = name.trim();
        String normalizedRealm = realmSlug.trim().toLowerCase(Locale.ROOT);
        String normalizedRegion = region.trim().toLowerCase(Locale.ROOT);

        // Lower-cased name keeps the cache key stable for "Jae" vs "jae" (WCL itself is case-insensitive).
        List<WclModel.Report> reports = client.recentReports(
                normalizedName.toLowerCase(Locale.ROOT), normalizedRealm, normalizedRegion, limit);

        List<RunCandidate> candidates = reports.stream()
                .flatMap(report -> {
                    Set<Integer> playerIds = playerActorIds(report, normalizedName, normalizedRealm);
                    return safe(report.fights()).stream()
                            .filter(fight -> isMatchingRun(fight, playerIds, minKeyLevel))
                            .map(fight -> new RunCandidate(report, fight, playerIds));
                })
                .toList();

        List<RunsResponse.Run> runs = fetchDeathsInParallel(candidates).stream()
                .sorted(Comparator.comparing(RunsResponse.Run::startedAt,
                        Comparator.nullsLast(Comparator.<Long>reverseOrder())))
                .toList();

        return new RunsResponse(normalizedName, normalizedRealm, normalizedRegion, minKeyLevel, runs);
    }

    /**
     * One HTTP call per run, so run them concurrently. Virtual threads make "one thread per blocking call"
     * cheap; try-with-resources waits for all tasks before closing the executor.
     */
    private List<RunsResponse.Run> fetchDeathsInParallel(List<RunCandidate> candidates) {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<RunsResponse.Run>> futures = candidates.stream()
                    .map(candidate -> executor.submit(() -> toRun(candidate)))
                    .toList();
            return futures.stream().map(DeathTrackerService::await).toList();
        }
    }

    private RunsResponse.Run toRun(RunCandidate candidate) {
        WclModel.Report report = candidate.report();
        WclModel.Fight fight = candidate.fight();

        List<RunsResponse.Death> deaths = client.deaths(report.code(), fight.id()).stream()
                .filter(entry -> candidate.playerIds().contains(entry.id()))
                .map(entry -> toDeath(entry, fight))
                .sorted(Comparator.comparingLong(RunsResponse.Death::offsetMs))
                .toList();

        Long startedAt = report.startTime() == null ? null : report.startTime() + fight.startTime();
        Long durationMs = fight.endTime() == null ? null : fight.endTime() - fight.startTime();

        return new RunsResponse.Run(
                report.code(),
                fight.id(),
                fight.name(),
                fight.keystoneLevel(),
                startedAt,
                durationMs,
                status(fight),
                upgrades(fight),
                REPORT_URL.formatted(report.code(), fight.id()),
                deaths);
    }

    static RunsResponse.RunStatus status(WclModel.Fight fight) {
        if (!Boolean.TRUE.equals(fight.kill())) {
            return RunsResponse.RunStatus.INCOMPLETE;
        }
        return upgrades(fight) > 0 ? RunsResponse.RunStatus.TIMED : RunsResponse.RunStatus.DEPLETED;
    }

    static int upgrades(WclModel.Fight fight) {
        if (!Boolean.TRUE.equals(fight.kill()) || fight.keystoneBonus() == null) {
            return 0;
        }
        return Math.max(0, fight.keystoneBonus());
    }

    private static RunsResponse.Death toDeath(WclModel.DeathEntry entry, WclModel.Fight fight) {
        long offsetMs = Math.max(0, entry.timestamp() - fight.startTime());
        WclModel.KillingBlow killingBlow = entry.killingBlow();
        String ability = killingBlow == null || killingBlow.name() == null || killingBlow.name().isBlank()
                ? UNKNOWN_ABILITY
                : killingBlow.name();
        Integer abilityId = killingBlow == null ? null : killingBlow.guid();
        return new RunsResponse.Death(formatOffset(offsetMs), offsetMs, ability, abilityId);
    }

    /** Actor ids in this report that belong to our character (same name, same realm when WCL knows it). */
    static Set<Integer> playerActorIds(WclModel.Report report, String name, String realmSlug) {
        if (report.masterData() == null) {
            return Set.of();
        }
        String simplifiedRealm = simplify(realmSlug);
        return safe(report.masterData().actors()).stream()
                .filter(actor -> actor.name() != null && actor.name().equalsIgnoreCase(name))
                .filter(actor -> actor.server() == null || actor.server().isEmpty()
                        || simplify(actor.server()).equals(simplifiedRealm))
                .map(WclModel.Actor::id)
                .collect(Collectors.toUnmodifiableSet());
    }

    static boolean isMatchingRun(WclModel.Fight fight, Set<Integer> playerIds, int minKeyLevel) {
        return fight.keystoneLevel() != null
                && fight.keystoneLevel() >= minKeyLevel
                && safe(fight.friendlyPlayers()).stream().anyMatch(playerIds::contains);
    }

    /** "Tarren Mill" / "tarren-mill" / "Kel'Thuzad" -> "tarrenmill" / "tarrenmill" / "kelthuzad". */
    static String simplify(String realm) {
        return realm.toLowerCase(Locale.ROOT).replaceAll("[-\\s'’]", "");
    }

    /** 83_400 ms -> "1:23". */
    static String formatOffset(long offsetMs) {
        long totalSeconds = offsetMs / 1000;
        return "%d:%02d".formatted(totalSeconds / 60, totalSeconds % 60);
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static <T> T await(Future<T> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new WarcraftLogsApiException("Interrupted while fetching deaths", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new WarcraftLogsApiException("Failed to fetch deaths", e.getCause());
        }
    }

    private record RunCandidate(WclModel.Report report, WclModel.Fight fight, Set<Integer> playerIds) {
    }
}
