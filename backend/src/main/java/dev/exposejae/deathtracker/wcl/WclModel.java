package dev.exposejae.deathtracker.wcl;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Java records mirroring the subset of the Warcraft Logs GraphQL schema we query.
 * Jackson maps JSON objects onto record components by name; unknown fields are ignored.
 */
public final class WclModel {

    private WclModel() {
    }

    /** One page of {@code character.recentReports(limit, page)}, lightweight fields only. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportPage(List<ReportSummary> data, @JsonProperty("has_more_pages") boolean hasMorePages) {
    }

    /**
     * Just enough to decide whether we already know a report: {@code endTime} grows while a log is
     * still being uploaded live, so (code, endTime) identifies an immutable version of a report.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReportSummary(String code, Long startTime, Long endTime, ZoneRef zone) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ZoneRef(int id) {
    }

    /** {@code startTime}/{@code endTime} are epoch millis; fight times are relative to {@code startTime}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Report(String code, Long startTime, Long endTime, ZoneRef zone, List<Fight> fights,
                         MasterData masterData) {
    }

    /**
     * {@code keystoneLevel} is null for non-Mythic+ fights (raids, trash, ...).
     * {@code kill} is true when the key was completed; {@code keystoneBonus} is the number of upgrade
     * levels (1-3) for a timed key, 0 or null when it was completed over time.
     * {@code encounterId} identifies the dungeon within the season zone; {@code friendlySpecs} matches
     * {@code friendlyPlayers} index by index.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Fight(int id, String name, @JsonProperty("encounterID") Integer encounterId, Integer keystoneLevel,
                        long startTime, Long endTime, List<Integer> friendlyPlayers, List<String> friendlySpecs,
                        Boolean kill, Integer keystoneBonus) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MasterData(List<Actor> actors) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Actor(int id, String name, String server) {
    }

    /** Shape of the {@code table(dataType: Deaths)} JSON scalar. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DeathsTable(DeathsTableData data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DeathsTableData(List<DeathEntry> entries) {
    }

    /** {@code id} is the actor id of whoever died; {@code timestamp} is relative to the report start. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DeathEntry(int id, String name, long timestamp, KillingBlow killingBlow) {
    }

    /** {@code guid} is the spell id, handy for building a Wowhead link. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record KillingBlow(String name, Integer guid) {
    }

    /** Everyone's deaths in one fight plus the actor ids that played a tank spec in it. */
    public record FightDeaths(List<DeathEntry> entries, Set<Integer> tankIds) {
    }

    /** A rankings zone, e.g. "Mythic+ Season 2"; for M+ its encounters are the season's dungeons. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Zone(int id, String name, Boolean frozen, List<Encounter> encounters) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Encounter(int id, String name) {
    }

    /** {@code rateLimitData}: the API key's hourly point budget; {@code pointsResetIn} is in seconds. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RateLimitData(Integer limitPerHour, Double pointsSpentThisHour, Integer pointsResetIn) {
    }
}
