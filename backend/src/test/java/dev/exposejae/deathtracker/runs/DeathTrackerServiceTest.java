package dev.exposejae.deathtracker.runs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.exposejae.deathtracker.wcl.CharacterNotFoundException;
import dev.exposejae.deathtracker.wcl.WarcraftLogsClient;
import dev.exposejae.deathtracker.wcl.WclModel.Actor;
import dev.exposejae.deathtracker.wcl.WclModel.DeathEntry;
import dev.exposejae.deathtracker.wcl.WclModel.Fight;
import dev.exposejae.deathtracker.wcl.WclModel.KillingBlow;
import dev.exposejae.deathtracker.wcl.WclModel.MasterData;
import dev.exposejae.deathtracker.wcl.WclModel.Report;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Plain unit test: no Spring context, the API is replaced by an in-memory fake. */
class DeathTrackerServiceTest {

    private final FakeWarcraftLogsClient client = new FakeWarcraftLogsClient();
    private final DeathTrackerService service = new DeathTrackerService(client);

    @Test
    void keepsOnlyKeysAtOrAboveMinLevelThatThePlayerTookPartIn() {
        client.reports = List.of(new Report("rep1", 1_700_000_000_000L,
                List.of(
                        fight(1, "Ara-Kara", 12, List.of(5, 6)),
                        fight(2, "The Stonevault", 9, List.of(5)),     // too low
                        fight(3, "Mists of Tirna Scithe", 15, List.of(6)), // player not in it
                        fight(4, "Trash", null, List.of(5))),           // not a keystone
                actors(new Actor(5, "Jae", "Tarren Mill"), new Actor(6, "Other", "Tarren Mill"))));

        RunsResponse response = service.findRuns("jae", "tarren-mill", "EU", 10, 10);

        assertThat(response.runs()).extracting(RunsResponse.Run::fightId).containsExactly(1);
        RunsResponse.Run run = response.runs().getFirst();
        assertThat(run.dungeon()).isEqualTo("Ara-Kara");
        assertThat(run.keyLevel()).isEqualTo(12);
        assertThat(run.url()).isEqualTo("https://www.warcraftlogs.com/reports/rep1?fight=1");
        assertThat(run.startedAt()).isEqualTo(1_700_000_000_000L + 1_000L);
        assertThat(response.region()).isEqualTo("eu");
    }

    @Test
    void mapsOnlyThePlayersDeathsWithTimeIntoRunAndKillingBlow() {
        client.reports = List.of(new Report("rep1", 0L, List.of(fight(1, "Ara-Kara", 12, List.of(5, 6))),
                actors(new Actor(5, "Jae", "Tarren Mill"), new Actor(6, "Other", "Tarren Mill"))));
        client.deaths.put("rep1#1", List.of(
                new DeathEntry(5, "Jae", 1_000 + 200_500, null),
                new DeathEntry(6, "Other", 1_000 + 50_000, new KillingBlow("Something", 1)),
                new DeathEntry(5, "Jae", 1_000 + 83_400, new KillingBlow("Shadow Bolt", 12345))));

        List<RunsResponse.Death> deaths = service.findRuns("Jae", "tarren-mill", "eu", 10, 10)
                .runs().getFirst().deaths();

        assertThat(deaths).containsExactly(
                new RunsResponse.Death("1:23", 83_400, "Shadow Bolt", 12345),
                new RunsResponse.Death("3:20", 200_500, "unknown", null));
    }

    @Test
    void returnsEmptyDeathListForCleanRuns() {
        client.reports = List.of(new Report("rep1", 0L, List.of(fight(1, "Ara-Kara", 12, List.of(5))),
                actors(new Actor(5, "Jae", ""))));

        assertThat(service.findRuns("Jae", "tarren-mill", "eu", 10, 10).runs().getFirst().deaths()).isEmpty();
    }

    @Test
    void ignoresSameNamedPlayerFromAnotherRealm() {
        Report report = new Report("rep1", 0L, List.of(),
                actors(new Actor(5, "Jae", "Tarren Mill"), new Actor(7, "Jae", "Kazzak"), new Actor(8, "JAE", null)));

        assertThat(DeathTrackerService.playerActorIds(report, "jae", "tarren-mill")).isEqualTo(Set.of(5, 8));
    }

    @Test
    void sortsRunsNewestFirst() {
        client.reports = List.of(
                new Report("old", 1_000_000L, List.of(fight(1, "A", 10, List.of(5))), actors(new Actor(5, "Jae", null))),
                new Report("new", 9_000_000L, List.of(fight(1, "B", 10, List.of(5))), actors(new Actor(5, "Jae", null))));

        assertThat(service.findRuns("Jae", "tarren-mill", "eu", 2, 10).runs())
                .extracting(RunsResponse.Run::reportCode)
                .containsExactly("new", "old");
    }

    @Test
    void propagatesCharacterNotFound() {
        client.notFound = true;

        assertThatThrownBy(() -> service.findRuns("Nobody", "tarren-mill", "eu", 10, 10))
                .isInstanceOf(CharacterNotFoundException.class);
    }

    @ParameterizedTest
    @CsvSource({"0, 0:00", "999, 0:00", "83400, 1:23", "600000, 10:00", "3725000, 62:05"})
    void formatsOffsetAsMinutesAndSeconds(long offsetMs, String expected) {
        assertThat(DeathTrackerService.formatOffset(offsetMs)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"',
            value = {"Tarren Mill|tarrenmill", "tarren-mill|tarrenmill", "Kel'Thuzad|kelthuzad"})
    void simplifiesRealmNames(String realm, String expected) {
        assertThat(DeathTrackerService.simplify(realm)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "true, 3, TIMED, 3",
            "true, 1, TIMED, 1",
            "true, 0, DEPLETED, 0",
            "true, null, DEPLETED, 0",
            "false, 0, INCOMPLETE, 0",
            "null, null, INCOMPLETE, 0"})
    void derivesRunStatusFromKillAndKeystoneBonus(Boolean kill, Integer bonus,
                                                  RunsResponse.RunStatus expectedStatus, int expectedUpgrades) {
        Fight fight = new Fight(1, "Ara-Kara", 12, 0L, 1_000L, List.of(5), kill, bonus);

        assertThat(DeathTrackerService.status(fight)).isEqualTo(expectedStatus);
        assertThat(DeathTrackerService.upgrades(fight)).isEqualTo(expectedUpgrades);
    }

    private static Fight fight(int id, String name, Integer keyLevel, List<Integer> players) {
        return new Fight(id, name, keyLevel, 1_000L, 1_801_000L, players, true, 1);
    }

    private static MasterData actors(Actor... actors) {
        return new MasterData(List.of(actors));
    }

    private static final class FakeWarcraftLogsClient implements WarcraftLogsClient {
        List<Report> reports = List.of();
        Map<String, List<DeathEntry>> deaths = new HashMap<>();
        boolean notFound;

        @Override
        public List<Report> recentReports(String name, String realmSlug, String region, int limit) {
            if (notFound) {
                throw new CharacterNotFoundException(name, realmSlug, region);
            }
            return reports;
        }

        @Override
        public List<DeathEntry> deaths(String reportCode, int fightId) {
            return deaths.getOrDefault(reportCode + "#" + fightId, List.of());
        }
    }
}
