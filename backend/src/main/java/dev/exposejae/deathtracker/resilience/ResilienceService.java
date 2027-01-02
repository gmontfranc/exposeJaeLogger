package dev.exposejae.deathtracker.resilience;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import dev.exposejae.deathtracker.config.WclProperties;
import dev.exposejae.deathtracker.reports.FetchContext;
import dev.exposejae.deathtracker.reports.ReportService;
import dev.exposejae.deathtracker.runs.DeathTrackerService;
import dev.exposejae.deathtracker.runs.RunsResponse;
import dev.exposejae.deathtracker.wcl.WarcraftLogsApiException;
import dev.exposejae.deathtracker.wcl.WclModel;
import org.springframework.stereotype.Service;

/**
 * Reads the character's keys of the current season and hands them to {@link ResilienceCalculator}.
 */
@Service
public class ResilienceService {

    private final ReportService reportService;
    private final WclProperties.Season seasonProperties;

    public ResilienceService(ReportService reportService, WclProperties properties) {
        this.reportService = reportService;
        this.seasonProperties = properties.season();
    }

    public ResilienceResponse resilience(String name, String realmSlug, String region, ZoneId zone,
                                         FetchContext context) {
        String normalizedName = name.trim();
        String normalizedRealm = realmSlug.trim().toLowerCase(Locale.ROOT);
        String normalizedRegion = region.trim().toLowerCase(Locale.ROOT);

        WclModel.Zone season = currentSeason(context);
        Long since = seasonProperties.start() == null
                ? null
                : seasonProperties.start().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        ReportService.SeasonReports seasonReports = reportService.seasonReports(normalizedName.toLowerCase(Locale.ROOT),
                normalizedRealm, normalizedRegion, season.id(), seasonProperties.maxReports(), since, context);

        Set<Integer> dungeonIds = season.encounters().stream().map(WclModel.Encounter::id).collect(Collectors.toSet());
        List<ResilienceCalculator.KeyRun> keys = seasonReports.reports().stream()
                .flatMap(report -> keysOf(report, normalizedName, normalizedRealm, dungeonIds).stream())
                .toList();

        ResilienceCalculator.Progress progress = ResilienceCalculator.compute(season.encounters(), keys, zone,
                seasonProperties.dayStartHour());
        return new ResilienceResponse(normalizedName, normalizedRealm, normalizedRegion,
                new ResilienceResponse.Season(season.id(), season.name()), zone.getId(), seasonProperties.dayStartHour(),
                progress.resilience(), progress.dungeons(), progress.levels(), progress.nextLevel(),
                seasonReports.reportsScanned(), progress.keysCounted(), seasonReports.truncated(), context.notice());
    }

    private static List<ResilienceCalculator.KeyRun> keysOf(WclModel.Report report, String name, String realmSlug,
                                                           Set<Integer> dungeonIds) {
        if (report.startTime() == null || report.fights() == null) {
            return List.of();
        }
        Set<Integer> playerIds = DeathTrackerService.playerActorIds(report, name, realmSlug);
        return report.fights().stream()
                .filter(fight -> fight.keystoneLevel() != null && fight.encounterId() != null
                        && dungeonIds.contains(fight.encounterId()))
                .filter(fight -> fight.friendlyPlayers() != null && fight.friendlyPlayers().stream().anyMatch(playerIds::contains))
                .map(fight -> new ResilienceCalculator.KeyRun(
                        fight.encounterId(),
                        fight.keystoneLevel(),
                        report.startTime() + fight.startTime(),
                        fight.endTime() == null ? 0 : Math.max(0, fight.endTime() - fight.startTime()),
                        DeathTrackerService.status(fight) == RunsResponse.RunStatus.TIMED))
                .toList();
    }

    /**
     * The configured zone ({@code wcl.season.zone-id}), otherwise the newest Mythic+ zone Warcraft Logs knows,
     * preferring one that is not frozen (i.e. the season is still running).
     */
    WclModel.Zone currentSeason(FetchContext context) {
        List<WclModel.Zone> zones = reportService.zones(context).stream()
                .filter(zone -> zone.encounters() != null && !zone.encounters().isEmpty())
                .toList();
        if (seasonProperties.zoneId() != null) {
            return zones.stream().filter(zone -> zone.id() == seasonProperties.zoneId()).findFirst()
                    .orElseThrow(() -> new WarcraftLogsApiException(
                            "Configured season zone " + seasonProperties.zoneId() + " was not found on Warcraft Logs"));
        }
        return zones.stream()
                .filter(zone -> zone.name() != null && zone.name().toLowerCase(Locale.ROOT).contains("mythic+"))
                .max(Comparator.comparing((WclModel.Zone zone) -> !Boolean.TRUE.equals(zone.frozen()))
                        .thenComparingInt(WclModel.Zone::id))
                .orElseThrow(() -> new WarcraftLogsApiException("Could not find the current Mythic+ season on Warcraft Logs"));
    }
}
