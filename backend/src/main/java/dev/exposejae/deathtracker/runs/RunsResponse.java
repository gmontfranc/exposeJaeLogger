package dev.exposejae.deathtracker.runs;

import java.util.List;

/** JSON returned by {@code GET /api/characters/{region}/{realm}/{name}/runs}. */
public record RunsResponse(String character, String realm, String region, int minKeyLevel, List<Run> runs) {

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
     * @param time        "m:ss" into the run
     * @param offsetMs    milliseconds into the run
     * @param killingBlow ability name, or "unknown"
     * @param abilityId   spell id of the killing blow, if known
     */
    public record Death(String time, long offsetMs, String killingBlow, Integer abilityId) {
    }
}
