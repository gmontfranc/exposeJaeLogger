package dev.exposejae.deathtracker.runs;

import java.util.List;

/** JSON returned by {@code GET /api/characters/{region}/{realm}/{name}/runs}. */
public record RunsResponse(String character, String realm, String region, int minKeyLevel, List<Run> runs) {

    /**
     * One Mythic+ run the character took part in.
     *
     * @param startedAt  epoch millis, or null if unknown
     * @param durationMs run duration, or null if unknown
     */
    public record Run(String reportCode, int fightId, String dungeon, int keyLevel,
                      Long startedAt, Long durationMs, String url, List<Death> deaths) {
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
