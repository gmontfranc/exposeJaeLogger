package dev.exposejae.deathtracker.reports;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.exposejae.deathtracker.wcl.WclModel;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link ReportStore} on top of Spring's fluent {@link JdbcClient}: plain SQL, no ORM. The schema is created
 * and versioned by Flyway (src/main/resources/db/migration); the data itself is kept as JSON text.
 */
@Repository
public class JdbcReportStore implements ReportStore {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public JdbcReportStore(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public Map<String, WclModel.Report> findReports(Collection<String> codes) {
        if (codes.isEmpty()) {
            return Map.of();
        }
        // A collection bound to a named parameter is expanded to "in (?, ?, ...)".
        return jdbc.sql("select payload from report where code in (:codes)")
                .param("codes", codes)
                .query((rs, rowNum) -> fromJson(rs.getString("payload"), WclModel.Report.class))
                .list()
                .stream()
                .collect(Collectors.toMap(WclModel.Report::code, Function.identity(), (a, b) -> a));
    }

    @Override
    public void saveReport(WclModel.Report report) {
        if (report.code() == null || report.endTime() == null) {
            return;
        }
        // MERGE ... KEY is H2's upsert; PostgreSQL would use INSERT ... ON CONFLICT instead.
        jdbc.sql("merge into report (code, end_time, payload, fetched_at) key (code) values (:code, :endTime, :payload, :now)")
                .param("code", report.code())
                .param("endTime", report.endTime())
                .param("payload", toJson(report))
                .param("now", OffsetDateTime.now())
                .update();
    }

    @Override
    public Map<Integer, WclModel.FightDeaths> findFightDeaths(String reportCode, Long reportEndTime,
                                                             Collection<Integer> fightIds) {
        if (fightIds.isEmpty()) {
            return Map.of();
        }
        String versionFilter = reportEndTime == null ? "" : " and report_end_time = :endTime";
        JdbcClient.StatementSpec statement = jdbc.sql("""
                        select fight_id, payload from fight_deaths
                        where report_code = :code and fight_id in (:fightIds)""" + versionFilter)
                .param("code", reportCode)
                .param("fightIds", fightIds);
        if (reportEndTime != null) {
            statement = statement.param("endTime", reportEndTime);
        }
        List<Map.Entry<Integer, WclModel.FightDeaths>> rows = statement
                .query((rs, rowNum) -> Map.entry(rs.getInt("fight_id"),
                        fromJson(rs.getString("payload"), WclModel.FightDeaths.class)))
                .list();
        return rows.stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    @Transactional
    public void saveFightDeaths(String reportCode, long reportEndTime, Map<Integer, WclModel.FightDeaths> deathsByFight) {
        OffsetDateTime now = OffsetDateTime.now();
        deathsByFight.forEach((fightId, deaths) -> jdbc.sql("""
                        merge into fight_deaths (report_code, fight_id, report_end_time, payload, fetched_at)
                        key (report_code, fight_id) values (:code, :fightId, :endTime, :payload, :now)
                        """)
                .param("code", reportCode)
                .param("fightId", fightId)
                .param("endTime", reportEndTime)
                .param("payload", toJson(deaths))
                .param("now", now)
                .update());
    }

    @Override
    public Optional<ReportList> findReportList(String characterKey) {
        return findSnapshot("reports:" + characterKey, new TypeReference<ReportList>() {
        });
    }

    @Override
    public void saveReportList(String characterKey, ReportList reports) {
        saveSnapshot("reports:" + characterKey, reports);
    }

    @Override
    public Optional<List<WclModel.Zone>> findZones() {
        return findSnapshot("zones", new TypeReference<List<WclModel.Zone>>() {
        });
    }

    @Override
    public void saveZones(List<WclModel.Zone> zones) {
        saveSnapshot("zones", zones);
    }

    private <T> Optional<T> findSnapshot(String key, TypeReference<T> type) {
        return jdbc.sql("select payload from snapshot where snapshot_key = :key")
                .param("key", key)
                .query(String.class)
                .optional()
                .map(json -> fromJson(json, type));
    }

    private void saveSnapshot(String key, Object value) {
        jdbc.sql("merge into snapshot (snapshot_key, payload, fetched_at) key (snapshot_key) values (:key, :payload, :now)")
                .param("key", key)
                .param("payload", toJson(value))
                .param("now", OffsetDateTime.now())
                .update();
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize " + value.getClass().getSimpleName(), e);
        }
    }

    private <T> T fromJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not deserialize " + type.getSimpleName(), e);
        }
    }

    /** TypeReference keeps generic types such as {@code List<Zone>} that a plain Class cannot express. */
    private <T> T fromJson(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not deserialize " + type.getType(), e);
        }
    }
}
