package dev.exposejae.deathtracker.runs;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import dev.exposejae.deathtracker.config.WclProperties;
import dev.exposejae.deathtracker.reports.FetchContext;
import dev.exposejae.deathtracker.reports.ReportService;
import dev.exposejae.deathtracker.wcl.WclModel;
import org.springframework.stereotype.Service;

/**
 * Port of the original Python script: find the character's recent M+ runs and their deaths.
 */
@Service
public class DeathTrackerService {

    static final String REPORT_URL = "https://www.warcraftlogs.com/reports/%s?fight=%d";
    static final String UNKNOWN_ABILITY = "unknown";
    /** Tank specialisations, used when Warcraft Logs' role assignment (playerDetails) is not available. */
    static final Set<String> TANK_SPECS = Set.of("blood", "protection", "guardian", "brewmaster", "vengeance");

    private final ReportService reportService;
    private final long tankDeathWindowMs;

    public DeathTrackerService(ReportService reportService, WclProperties properties) {
        this.reportService = reportService;
        this.tankDeathWindowMs = properties.tankDeathWindow().toMillis();
    }

    public RunsResponse findRuns(String name, String realmSlug, String region, int minKeyLevel, int limit,
                                 FetchContext context) {
        String normalizedName = name.trim();
        String normalizedRealm = realmSlug.trim().toLowerCase(Locale.ROOT);
        String normalizedRegion = region.trim().toLowerCase(Locale.ROOT);

        // Lower-cased name keeps the cache key stable for "Jae" vs "jae" (WCL itself is case-insensitive).
        List<WclModel.Report> reports = reportService.recentReports(
                normalizedName.toLowerCase(Locale.ROOT), normalizedRealm, normalizedRegion, limit, context);

        // One task per report: each fetches the deaths of all its matching fights in a single request.
        List<Callable<List<RunsResponse.Run>>> tasks = reports.stream()
                .<Callable<List<RunsResponse.Run>>>map(report -> () -> runsOf(report, normalizedName, normalizedRealm, minKeyLevel, context))
                .toList();

        List<RunsResponse.Run> runs = ReportService.inParallel(tasks).stream()
                .flatMap(List::stream)
                .sorted(Comparator.comparing(RunsResponse.Run::startedAt,
                        Comparator.nullsLast(Comparator.<Long>reverseOrder())))
                .toList();

        return new RunsResponse(normalizedName, normalizedRealm, normalizedRegion, minKeyLevel, tankDeathWindowMs, runs,
                context.notice());
    }

    private List<RunsResponse.Run> runsOf(WclModel.Report report, String name, String realmSlug, int minKeyLevel,
                                          FetchContext context) {
        Set<Integer> playerIds = playerActorIds(report, name, realmSlug);
        List<WclModel.Fight> fights = safe(report.fights()).stream()
                .filter(fight -> isMatchingRun(fight, playerIds, minKeyLevel))
                .toList();
        if (fights.isEmpty()) {
            return List.of();
        }
        Map<Integer, WclModel.FightDeaths> deaths = reportService.fightDeaths(report,
                fights.stream().map(WclModel.Fight::id).toList(), context);
        // A run whose deaths could not be loaded is left out rather than shown as "no deaths".
        List<WclModel.Fight> known = fights.stream().filter(fight -> deaths.containsKey(fight.id())).toList();
        context.skippedRuns(fights.size() - known.size());
        return known.stream()
                .map(fight -> toRun(report, fight, playerIds, deaths.get(fight.id())))
                .toList();
    }

    private RunsResponse.Run toRun(WclModel.Report report, WclModel.Fight fight, Set<Integer> playerIds,
                                   WclModel.FightDeaths fightDeaths) {
        List<WclModel.DeathEntry> entries = fightDeaths == null ? List.of() : safe(fightDeaths.entries());
        Set<Integer> tankIds = tankIds(fight, fightDeaths);
        List<WclModel.DeathEntry> tankDeaths = entries.stream()
                // Our own death never "explains" itself, even when we are the tank.
                .filter(entry -> tankIds.contains(entry.id()) && !playerIds.contains(entry.id()))
                .toList();

        List<RunsResponse.Death> deaths = entries.stream()
                .filter(entry -> playerIds.contains(entry.id()))
                .map(entry -> toDeath(entry, fight, precedingTankDeath(entry, tankDeaths, tankDeathWindowMs)))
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

    /**
     * Tanks of a fight: Warcraft Logs' own role assignment when we have it, otherwise derived from the
     * players' specs ({@code friendlySpecs} is index-aligned with {@code friendlyPlayers}).
     */
    static Set<Integer> tankIds(WclModel.Fight fight, WclModel.FightDeaths fightDeaths) {
        if (fightDeaths != null && fightDeaths.tankIds() != null && !fightDeaths.tankIds().isEmpty()) {
            return fightDeaths.tankIds();
        }
        List<Integer> players = safe(fight.friendlyPlayers());
        List<String> specs = safe(fight.friendlySpecs());
        return IntStream.range(0, Math.min(players.size(), specs.size()))
                .filter(i -> isTankSpec(specs.get(i)))
                .mapToObj(players::get)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** "Protection", "Warrior-Protection" -> true. */
    static boolean isTankSpec(String spec) {
        if (spec == null) {
            return false;
        }
        String name = spec.substring(spec.lastIndexOf('-') + 1).trim().toLowerCase(Locale.ROOT);
        return TANK_SPECS.contains(name);
    }

    /** The latest tank death at most {@code windowMs} before this death, if any. */
    static WclModel.DeathEntry precedingTankDeath(WclModel.DeathEntry death, List<WclModel.DeathEntry> tankDeaths,
                                                  long windowMs) {
        return tankDeaths.stream()
                .filter(tank -> tank.timestamp() <= death.timestamp() && death.timestamp() - tank.timestamp() <= windowMs)
                .max(Comparator.comparingLong(WclModel.DeathEntry::timestamp))
                .orElse(null);
    }

    public static RunsResponse.RunStatus status(WclModel.Fight fight) {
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

    private static RunsResponse.Death toDeath(WclModel.DeathEntry entry, WclModel.Fight fight,
                                              WclModel.DeathEntry tankDeath) {
        long offsetMs = Math.max(0, entry.timestamp() - fight.startTime());
        WclModel.KillingBlow killingBlow = entry.killingBlow();
        String ability = killingBlow == null || killingBlow.name() == null || killingBlow.name().isBlank()
                ? UNKNOWN_ABILITY
                : killingBlow.name();
        Integer abilityId = killingBlow == null ? null : killingBlow.guid();
        RunsResponse.TankDeath afterTankDeath = tankDeath == null ? null : new RunsResponse.TankDeath(
                tankDeath.name(), formatOffset(Math.max(0, tankDeath.timestamp() - fight.startTime())));
        return new RunsResponse.Death(formatOffset(offsetMs), offsetMs, ability, abilityId, afterTankDeath);
    }

    /** Actor ids in this report that belong to our character (same name, same realm when WCL knows it). */
    public static Set<Integer> playerActorIds(WclModel.Report report, String name, String realmSlug) {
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
    public static String formatOffset(long offsetMs) {
        long totalSeconds = offsetMs / 1000;
        return "%d:%02d".formatted(totalSeconds / 60, totalSeconds % 60);
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
