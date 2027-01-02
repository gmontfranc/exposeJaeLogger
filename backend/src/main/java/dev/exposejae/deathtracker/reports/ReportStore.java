package dev.exposejae.deathtracker.reports;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.exposejae.deathtracker.wcl.WclModel;

/**
 * Durable storage for data fetched from Warcraft Logs, so it survives restarts and is never fetched twice.
 * <p>
 * A report is identified by its code, but a log that is still being uploaded live keeps growing. Its
 * {@code endTime} changes every time, so callers only trust stored data whose end time matches the one
 * Warcraft Logs reports now.
 */
public interface ReportStore {

    /** Stored reports by code (whatever their end time); unknown codes are absent from the map. */
    Map<String, WclModel.Report> findReports(Collection<String> codes);

    void saveReport(WclModel.Report report);

    /**
     * Stored deaths of the given fights, only if they were fetched for this exact version of the report.
     *
     * @param reportEndTime the version to match, or null to accept any stored version (fallback when offline)
     */
    Map<Integer, WclModel.FightDeaths> findFightDeaths(String reportCode, Long reportEndTime, Collection<Integer> fightIds);

    void saveFightDeaths(String reportCode, long reportEndTime, Map<Integer, WclModel.FightDeaths> deathsByFight);

    /** The longest report list we ever fetched for this character (key: "name|realm|region"). */
    Optional<ReportList> findReportList(String characterKey);

    void saveReportList(String characterKey, ReportList reports);

    /** The last zone list fetched from Warcraft Logs, used when it cannot be called. */
    Optional<List<WclModel.Zone>> findZones();

    void saveZones(List<WclModel.Zone> zones);
}
