package dev.exposejae.deathtracker.resilience;

import java.util.List;

import dev.exposejae.deathtracker.reports.DataNotice;

/**
 * JSON returned by {@code GET /api/characters/{region}/{realm}/{name}/resilience}.
 * <p>
 * Resilience N = every dungeon of the season has been timed at keystone level N or higher.
 *
 * @param dayStartHour   hour (user time) at which a new "day" starts for daysPlayed/calendarDays, so a session
 *                       that runs past midnight counts as one day
 * @param resilience     highest N reached, or null while some dungeon was never timed
 * @param levels         the effort it took to reach each level, lowest first
 * @param nextLevel      the next level to reach and the dungeons still missing for it
 * @param reportsScanned how many recent reports were read
 * @param keysCounted    distinct keys of the season found in those reports
 * @param truncated      true when the report limit was hit before the start of the season
 * @param notice         set when (part of) the data comes from storage only, e.g. Warcraft Logs rate limit
 */
public record ResilienceResponse(String character, String realm, String region, Season season, String timeZone,
                                 int dayStartHour, Integer resilience, List<Dungeon> dungeons, List<Level> levels,
                                 NextLevel nextLevel, int reportsScanned, int keysCounted, boolean truncated,
                                 DataNotice notice) {

    public record Season(int zoneId, String name) {
    }

    /** @param bestTimedLevel highest key timed in this dungeon, or null if never timed */
    public record Dungeon(int encounterId, String name, Integer bestTimedLevel) {
    }

    /**
     * Effort from the first timed key at {@code level}+ up to the key that completed the set.
     * Every key played in between counts, timed or not.
     *
     * @param startedAt     epoch millis when the first timed key at this level or higher started
     * @param reachedAt     epoch millis when the key that completed the set ended
     * @param completedWith dungeon of that last key
     * @param keysPlayed    keys played in that span (timed or not)
     * @param timedKeys     how many of them were timed
     * @param timeInKeysMs  time spent inside those keys
     * @param daysPlayed    distinct days with at least one of those keys (days start at {@code dayStartHour})
     * @param calendarDays  days from the first to the last of those keys, for comparison (same day boundary)
     */
    public record Level(int level, long startedAt, long reachedAt, String completedWith, int keysPlayed, int timedKeys,
                       long timeInKeysMs, int daysPlayed, int calendarDays) {
    }

    /** @param missing dungeons not yet timed at {@code level} or higher */
    public record NextLevel(int level, List<Dungeon> missing) {
    }
}
