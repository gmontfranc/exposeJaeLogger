package dev.exposejae.deathtracker.reports;

import java.util.Collection;
import java.util.Map;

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

    /** Stored deaths of the given fights, only if they were fetched for this exact version of the report. */
    Map<Integer, WclModel.FightDeaths> findFightDeaths(String reportCode, long reportEndTime, Collection<Integer> fightIds);

    void saveFightDeaths(String reportCode, long reportEndTime, Map<Integer, WclModel.FightDeaths> deathsByFight);
}
