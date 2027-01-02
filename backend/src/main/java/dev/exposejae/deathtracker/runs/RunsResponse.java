package dev.exposejae.deathtracker.runs;

import java.util.List;

import dev.exposejae.deathtracker.reports.DataNotice;

/**
 * JSON returned by {@code GET /api/characters/{region}/{realm}/{name}/runs}.
 *
 * @param tankDeathWindowMs deaths this soon after a tank death are flagged with {@link Death#afterTankDeath()}
 * @param notice            set when (part of) the data comes from storage only, e.g. Warcraft Logs rate limit
 */
public record RunsResponse(String character, String realm, String region, int minKeyLevel, long tankDeathWindowMs,
                           List<Run> runs, DataNotice notice) {

    /**
     * One Mythic+ run the character took part in.
     *
     * @param startedAt  epoch millis, or null if unknown
     * @param durationMs run duration, or null if unknown
     * @param status     whether the key was timed, completed over time, or not completed
     * @param upgrades   keystone upgrade levels (1-3) for a timed key, otherwise 0
     */
    public record Run(String reportCode, int fightId, String dungeon, int keyLevel,
                      Long startedAt, Long durationMs, RunStatus status, int upgrades,
                      String url, List<Death> deaths) {
    }

    public enum RunStatus {
        /** Completed within the timer (keystone upgraded). */
        TIMED,
        /** Completed, but over time. */
        DEPLETED,
        /** Abandoned, wiped out, or the log stops before the end. */
        INCOMPLETE
    }

    /**
     * @param time           "m:ss" into the run
     * @param offsetMs       milliseconds into the run
     * @param killingBlow    ability name, or "unknown"
     * @param abilityId      spell id of the killing blow, if known
     * @param afterTankDeath the tank death shortly before this one, if any: such deaths are not the player's fault
     */
    public record Death(String time, long offsetMs, String killingBlow, Integer abilityId, TankDeath afterTankDeath) {
    }

    /**
     * @param tank name of the tank who died
     * @param time "m:ss" into the run
     */
    public record TankDeath(String tank, String time) {
    }
}
