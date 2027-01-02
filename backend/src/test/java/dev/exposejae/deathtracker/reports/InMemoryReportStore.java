package dev.exposejae.deathtracker.reports;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import dev.exposejae.deathtracker.wcl.WclModel;

/** {@link ReportStore} kept in maps, standing in for the database in unit tests. */
public class InMemoryReportStore implements ReportStore {

    private final Map<String, WclModel.Report> reports = new ConcurrentHashMap<>();
    private final Map<String, Long> deathsEndTime = new ConcurrentHashMap<>();
    private final Map<String, WclModel.FightDeaths> deaths = new ConcurrentHashMap<>();
    private final Map<String, ReportList> reportLists = new ConcurrentHashMap<>();
    private volatile List<WclModel.Zone> zones;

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
    public Map<Integer, WclModel.FightDeaths> findFightDeaths(String reportCode, Long reportEndTime,
                                                             Collection<Integer> fightIds) {
        Map<Integer, WclModel.FightDeaths> result = new HashMap<>();
        fightIds.forEach(id -> {
            String key = reportCode + "#" + id;
            if (deaths.containsKey(key) && (reportEndTime == null || Objects.equals(deathsEndTime.get(key), reportEndTime))) {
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

    @Override
    public Optional<ReportList> findReportList(String characterKey) {
        return Optional.ofNullable(reportLists.get(characterKey));
    }

    @Override
    public void saveReportList(String characterKey, ReportList reports) {
        reportLists.put(characterKey, reports);
    }

    @Override
    public Optional<List<WclModel.Zone>> findZones() {
        return Optional.ofNullable(zones);
    }

    @Override
    public void saveZones(List<WclModel.Zone> zones) {
        this.zones = zones;
    }
}
