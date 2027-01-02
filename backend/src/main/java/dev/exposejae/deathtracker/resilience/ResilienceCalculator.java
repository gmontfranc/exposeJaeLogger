package dev.exposejae.deathtracker.resilience;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import dev.exposejae.deathtracker.wcl.WclModel;

/**
 * Pure functions computing resilience progress from a player's keys: no Spring, no I/O, easy to unit test.
 */
public final class ResilienceCalculator {

    /** The same key logged by two group members shows up in two reports with (almost) the same start time. */
    static final long SAME_KEY_TOLERANCE_MS = 2 * 60 * 1000;

    private ResilienceCalculator() {
    }

    /**
     * One key the player took part in.
     *
     * @param startedAt epoch millis
     * @param timed     completed within the timer
     */
    public record KeyRun(int encounterId, int level, long startedAt, long durationMs, boolean timed) {
    }

    /** What {@link #compute} found; {@link ResilienceService} adds the request details around it. */
    public record Progress(Integer resilience, List<ResilienceResponse.Dungeon> dungeons,
                           List<ResilienceResponse.Level> levels, ResilienceResponse.NextLevel nextLevel, int keysCounted) {
    }

    /**
     * @param dayStartHour hour at which a new day starts in {@code zone} (e.g. 6: a key at 01:00 still belongs to
     *                     the previous evening), used for daysPlayed and calendarDays
     */
    public static Progress compute(List<WclModel.Encounter> dungeons, List<KeyRun> keys, ZoneId zone,
                                   int dayStartHour) {
        List<KeyRun> runs = dedupe(keys);
        Set<Integer> dungeonIds = dungeons.stream().map(WclModel.Encounter::id).collect(Collectors.toSet());
        runs = runs.stream().filter(run -> dungeonIds.contains(run.encounterId())).toList();

        Map<Integer, Integer> bestTimed = new HashMap<>();
        runs.stream().filter(KeyRun::timed).forEach(run -> bestTimed.merge(run.encounterId(), run.level(), Math::max));
        List<ResilienceResponse.Dungeon> dungeonBests = dungeons.stream()
                .map(dungeon -> new ResilienceResponse.Dungeon(dungeon.id(), dungeon.name(), bestTimed.get(dungeon.id())))
                .toList();

        Integer resilience = dungeons.isEmpty() || bestTimed.size() < dungeonIds.size()
                ? null
                : bestTimed.values().stream().min(Integer::compare).orElse(null);

        List<ResilienceResponse.Level> levels = new ArrayList<>();
        if (resilience != null) {
            int lowestTimed = runs.stream().filter(KeyRun::timed).mapToInt(KeyRun::level).min().orElseThrow();
            for (int level = lowestTimed; level <= resilience; level++) {
                levels.add(level(level, runs, dungeonIds, dungeons, zone, dayStartHour));
            }
        }

        return new Progress(resilience, dungeonBests, levels, nextLevel(resilience, dungeonBests), runs.size());
    }

    /**
     * Keys are in chronological order. The effort for level N spans from the first timed key at N+ to the key
     * after which every dungeon has a timed N+ key, i.e. the latest of the per-dungeon "first timed at N+".
     */
    static ResilienceResponse.Level level(int level, List<KeyRun> runs, Set<Integer> dungeonIds,
                                          List<WclModel.Encounter> dungeons, ZoneId zone,
                                          int dayStartHour) {
        Map<Integer, Integer> firstTimedIndex = new HashMap<>();
        for (int i = 0; i < runs.size(); i++) {
            KeyRun run = runs.get(i);
            if (run.timed() && run.level() >= level) {
                firstTimedIndex.putIfAbsent(run.encounterId(), i);
            }
        }
        int first = firstTimedIndex.values().stream().min(Integer::compare).orElseThrow();
        int last = dungeonIds.stream().mapToInt(firstTimedIndex::get).max().orElseThrow();
        List<KeyRun> span = runs.subList(first, last + 1);

        KeyRun completing = runs.get(last);
        LocalDate firstDay = day(runs.get(first).startedAt(), zone, dayStartHour);
        LocalDate lastDay = day(completing.startedAt(), zone, dayStartHour);
        String completedWith = dungeons.stream().filter(dungeon -> dungeon.id() == completing.encounterId())
                .map(WclModel.Encounter::name).findFirst().orElse(null);

        return new ResilienceResponse.Level(
                level,
                runs.get(first).startedAt(),
                completing.startedAt() + completing.durationMs(),
                completedWith,
                span.size(),
                (int) span.stream().filter(KeyRun::timed).count(),
                span.stream().mapToLong(KeyRun::durationMs).sum(),
                (int) span.stream().map(run -> day(run.startedAt(), zone, dayStartHour)).distinct().count(),
                (int) ChronoUnit.DAYS.between(firstDay, lastDay) + 1);
    }

    /** Next target: one above the current resilience, or the lowest level timed so far when not all dungeons are. */
    static ResilienceResponse.NextLevel nextLevel(Integer resilience, List<ResilienceResponse.Dungeon> dungeons) {
        if (dungeons.isEmpty()) {
            return null;
        }
        int target = resilience != null
                ? resilience + 1
                : dungeons.stream().map(ResilienceResponse.Dungeon::bestTimedLevel)
                        .filter(level -> level != null).min(Integer::compare).orElse(2);
        List<ResilienceResponse.Dungeon> missing = dungeons.stream()
                .filter(dungeon -> dungeon.bestTimedLevel() == null || dungeon.bestTimedLevel() < target)
                .toList();
        return new ResilienceResponse.NextLevel(target, missing);
    }

    /** Sorts chronologically and drops the copies of a key that several group members logged. */
    static List<KeyRun> dedupe(List<KeyRun> keys) {
        List<KeyRun> sorted = keys.stream().sorted(Comparator.comparingLong(KeyRun::startedAt)).toList();
        List<KeyRun> result = new ArrayList<>();
        for (KeyRun run : sorted) {
            boolean duplicate = false;
            for (int i = result.size() - 1; i >= 0 && run.startedAt() - result.get(i).startedAt() <= SAME_KEY_TOLERANCE_MS; i--) {
                KeyRun previous = result.get(i);
                if (previous.encounterId() == run.encounterId() && previous.level() == run.level()) {
                    duplicate = true;
                    // Keep the most complete copy (a log can stop early).
                    if (run.durationMs() > previous.durationMs() || run.timed() && !previous.timed()) {
                        result.set(i, run);
                    }
                    break;
                }
            }
            if (!duplicate) {
                result.add(run);
            }
        }
        return result;
    }

    /** The "gaming day" of an instant: with dayStartHour 6, Tuesday 01:30 still counts as Monday. */
    static LocalDate day(long epochMillis, ZoneId zone, int dayStartHour) {
        return Instant.ofEpochMilli(epochMillis).atZone(zone).minusHours(dayStartHour).toLocalDate();
    }
}
