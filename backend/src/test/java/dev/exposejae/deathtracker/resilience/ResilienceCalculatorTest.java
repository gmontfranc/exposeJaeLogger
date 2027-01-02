package dev.exposejae.deathtracker.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import dev.exposejae.deathtracker.resilience.ResilienceCalculator.KeyRun;
import dev.exposejae.deathtracker.wcl.WclModel.Encounter;
import org.junit.jupiter.api.Test;

class ResilienceCalculatorTest {

    private static final Encounter ARA_KARA = new Encounter(1, "Ara-Kara");
    private static final Encounter STONEVAULT = new Encounter(2, "The Stonevault");
    private static final Encounter MISTS = new Encounter(3, "Mists of Tirna Scithe");
    private static final List<Encounter> SEASON = List.of(ARA_KARA, STONEVAULT, MISTS);
    private static final long MINUTES_30 = 30 * 60 * 1000L;

    @Test
    void effortCountsKeysAndDaysPlayedNotCalendarDays() {
        // The user's example: first timed 22 on January 1st, the last missing one on January 21st, vacation in between.
        List<KeyRun> keys = List.of(
                key(ARA_KARA, 22, at(1, 20), true),
                key(STONEVAULT, 22, at(1, 21), false),
                key(MISTS, 22, at(2, 20), true),
                key(STONEVAULT, 22, at(21, 20), false),
                key(STONEVAULT, 22, at(21, 21), true));

        ResilienceCalculator.Progress progress = ResilienceCalculator.compute(SEASON, keys, ZoneOffset.UTC, 0);

        assertThat(progress.resilience()).isEqualTo(22);
        ResilienceResponse.Level level22 = progress.levels().getLast();
        assertThat(level22.level()).isEqualTo(22);
        assertThat(level22.keysPlayed()).isEqualTo(5);
        assertThat(level22.timedKeys()).isEqualTo(3);
        assertThat(level22.timeInKeysMs()).isEqualTo(5 * MINUTES_30);
        assertThat(level22.daysPlayed()).isEqualTo(3);
        assertThat(level22.calendarDays()).isEqualTo(21);
        assertThat(level22.completedWith()).isEqualTo("The Stonevault");
        assertThat(level22.startedAt()).isEqualTo(at(1, 20));
        assertThat(level22.reachedAt()).isEqualTo(at(21, 21) + MINUTES_30);
    }

    @Test
    void listsEveryLevelFromTheLowestTimedKeyUpToTheResilience() {
        List<KeyRun> keys = List.of(
                key(ARA_KARA, 10, at(1, 20), true),
                key(STONEVAULT, 11, at(2, 20), true),
                key(MISTS, 12, at(3, 20), true),
                key(ARA_KARA, 12, at(4, 20), true),
                key(STONEVAULT, 12, at(5, 20), true));

        ResilienceCalculator.Progress progress = ResilienceCalculator.compute(SEASON, keys, ZoneOffset.UTC, 0);

        assertThat(progress.resilience()).isEqualTo(12);
        assertThat(progress.levels()).extracting(ResilienceResponse.Level::level).containsExactly(10, 11, 12);
        // Level 10: reached on day 3 when Mists was timed (a higher key counts for every level below it).
        assertThat(progress.levels().getFirst().keysPlayed()).isEqualTo(3);
        // Level 12 starts with the first timed 12+ key (Mists, day 3).
        assertThat(progress.levels().getLast().keysPlayed()).isEqualTo(3);
        assertThat(progress.nextLevel().level()).isEqualTo(13);
        assertThat(progress.nextLevel().missing()).extracting(ResilienceResponse.Dungeon::name)
                .containsExactly("Ara-Kara", "The Stonevault", "Mists of Tirna Scithe");
    }

    @Test
    void noResilienceWhileADungeonWasNeverTimed() {
        List<KeyRun> keys = List.of(
                key(ARA_KARA, 15, at(1, 20), true),
                key(STONEVAULT, 14, at(2, 20), true),
                key(MISTS, 16, at(3, 20), false));

        ResilienceCalculator.Progress progress = ResilienceCalculator.compute(SEASON, keys, ZoneOffset.UTC, 0);

        assertThat(progress.resilience()).isNull();
        assertThat(progress.levels()).isEmpty();
        assertThat(progress.dungeons()).extracting(ResilienceResponse.Dungeon::bestTimedLevel).containsExactly(15, 14, null);
        assertThat(progress.nextLevel().level()).isEqualTo(14);
        assertThat(progress.nextLevel().missing()).extracting(ResilienceResponse.Dungeon::name)
                .containsExactly("Mists of Tirna Scithe");
    }

    @Test
    void theSameKeyLoggedByTwoGroupMembersCountsOnce() {
        List<KeyRun> keys = List.of(
                key(ARA_KARA, 15, at(1, 20), true),
                new KeyRun(ARA_KARA.id(), 15, at(1, 20) + 30_000, MINUTES_30 - 60_000, true),
                key(SEASON_OTHER_DUNGEON, 15, at(1, 21), true));

        assertThat(ResilienceCalculator.compute(SEASON, keys, ZoneOffset.UTC, 0).keysCounted()).isEqualTo(1);
    }

    @Test
    void daysAreCountedInTheUsersTimeZone() {
        // 23:30 and 00:30 UTC are the same evening in New York.
        List<KeyRun> keys = List.of(
                new KeyRun(ARA_KARA.id(), 10, at(1, 23) + MINUTES_30, MINUTES_30, true),
                new KeyRun(STONEVAULT.id(), 10, at(2, 0) + MINUTES_30, MINUTES_30, true),
                new KeyRun(MISTS.id(), 10, at(2, 1) + MINUTES_30, MINUTES_30, true));

        assertThat(ResilienceCalculator.compute(SEASON, keys, ZoneOffset.UTC, 0).levels().getFirst().daysPlayed()).isEqualTo(2);
        assertThat(ResilienceCalculator.compute(SEASON, keys, ZoneId.of("America/New_York"), 0).levels().getFirst().daysPlayed())
                .isEqualTo(1);
    }

    @Test
    void aSessionPastMidnightCountsAsOneDayWithTheDayBoundary() {
        // 22:00, 23:30 and 01:00 (next calendar day): with days starting at 06:00 it is one evening.
        List<KeyRun> keys = List.of(
                new KeyRun(ARA_KARA.id(), 10, at(1, 22), MINUTES_30, true),
                new KeyRun(STONEVAULT.id(), 10, at(1, 23) + MINUTES_30, MINUTES_30, true),
                new KeyRun(MISTS.id(), 10, at(2, 1), MINUTES_30, true));

        ResilienceResponse.Level midnight = ResilienceCalculator.compute(SEASON, keys, ZoneOffset.UTC, 0).levels().getFirst();
        ResilienceResponse.Level sixAm = ResilienceCalculator.compute(SEASON, keys, ZoneOffset.UTC, 6).levels().getFirst();

        assertThat(midnight.daysPlayed()).isEqualTo(2);
        assertThat(midnight.calendarDays()).isEqualTo(2);
        assertThat(sixAm.daysPlayed()).isEqualTo(1);
        assertThat(sixAm.calendarDays()).isEqualTo(1);
    }

    private static final Encounter SEASON_OTHER_DUNGEON = new Encounter(99, "Not in this season");

    private static KeyRun key(Encounter dungeon, int level, long startedAt, boolean timed) {
        return new KeyRun(dungeon.id(), level, startedAt, MINUTES_30, timed);
    }

    private static long at(int dayOfJanuary, int hour) {
        return LocalDateTime.of(2026, 1, dayOfJanuary, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli();
    }
}
