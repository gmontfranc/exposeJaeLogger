package dev.exposejae.deathtracker.reports;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.exposejae.deathtracker.wcl.WclModel;

/** {@link ReportStore} kept in maps, standing in for the database in unit tests. */
public class InMemoryReportStore implements ReportStore {

    private final Map<String, WclModel.Report> reports = new ConcurrentHashMap<>();
    private final Map<String, Long> deathsEndTime = new ConcurrentHashMap<>();
    private final Map<String, WclModel.FightDeaths> deaths = new ConcurrentHashMap<>();

    @Override
    public Map<String, WclModel.Report> findReports(Collection<String> codes) {
        Map<String, WclModel.Report> result = new HashMap<>();
        codes.forEach(code -> {
            if (reports.containsKey(code)) {
                result.put(code, reports.get(code));
            }
        });
        return result;
    }

    @Override
    public void saveReport(WclModel.Report report) {
        reports.put(report.code(), report);
    }

    @Override
    public Map<Integer, WclModel.FightDeaths> findFightDeaths(String reportCode, long reportEndTime,
                                                             Collection<Integer> fightIds) {
        Map<Integer, WclModel.FightDeaths> result = new HashMap<>();
        fightIds.forEach(id -> {
            String key = reportCode + "#" + id;
            if (deaths.containsKey(key) && deathsEndTime.get(key) == reportEndTime) {
                result.put(id, deaths.get(key));
            }
        });
        return result;
    }

    @Override
    public void saveFightDeaths(String reportCode, long reportEndTime, Map<Integer, WclModel.FightDeaths> deathsByFight) {
        deathsByFight.forEach((id, fightDeaths) -> {
            deaths.put(reportCode + "#" + id, fightDeaths);
            deathsEndTime.put(reportCode + "#" + id, reportEndTime);
        });
    }
}
