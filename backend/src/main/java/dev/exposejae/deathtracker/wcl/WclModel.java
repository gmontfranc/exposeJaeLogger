package dev.exposejae.deathtracker.wcl;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Java records mirroring the subset of the Warcraft Logs GraphQL schema we query.
 * Jackson maps JSON objects onto record components by name; unknown fields are ignored.
 */
public final class WclModel {

    private WclModel() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WclCharacter(RecentReports recentReports) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RecentReports(List<Report> data) {
    }

    /** {@code startTime} is epoch millis of the report start; fight times are relative to it. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Report(String code, Long startTime, List<Fight> fights, MasterData masterData) {
    }

    /**
     * {@code keystoneLevel} is null for non-Mythic+ fights (raids, trash, ...).
     * {@code kill} is true when the key was completed; {@code keystoneBonus} is the number of upgrade
     * levels (1-3) for a timed key, 0 or null when it was completed over time.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Fight(int id, String name, Integer keystoneLevel, long startTime, Long endTime,
                        List<Integer> friendlyPlayers, Boolean kill, Integer keystoneBonus) {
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
}
