package dev.exposejae.deathtracker.runs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import dev.exposejae.deathtracker.config.WclProperties;
import dev.exposejae.deathtracker.reports.DataNotice;
import dev.exposejae.deathtracker.reports.FakeWarcraftLogsClient;
import dev.exposejae.deathtracker.reports.FetchContext;
import dev.exposejae.deathtracker.reports.InMemoryReportStore;
import dev.exposejae.deathtracker.reports.NoStoredDataException;
import dev.exposejae.deathtracker.reports.ReportService;
import dev.exposejae.deathtracker.wcl.CharacterNotFoundException;
import dev.exposejae.deathtracker.wcl.WclModel.Actor;
import dev.exposejae.deathtracker.wcl.WclModel.DeathEntry;
import dev.exposejae.deathtracker.wcl.WclModel.Fight;
import dev.exposejae.deathtracker.wcl.WclModel.FightDeaths;
import dev.exposejae.deathtracker.wcl.WclModel.KillingBlow;
import dev.exposejae.deathtracker.wcl.WclModel.MasterData;
import dev.exposejae.deathtracker.wcl.WclModel.Report;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

/** Plain unit test: no Spring context; Warcraft Logs and the database are replaced by in-memory fakes. */
class DeathTrackerServiceTest {

    private static final WclProperties PROPERTIES = new WclProperties("http://localhost", "wcl", Duration.ofSeconds(20),
            new WclProperties.Season(null, null, 300, 6));

    private final FakeWarcraftLogsClient client = new FakeWarcraftLogsClient();
    private final InMemoryReportStore store = new InMemoryReportStore();
    private final DeathTrackerService service = newService(new ConcurrentMapCacheManager());

    private DeathTrackerService newService(ConcurrentMapCacheManager cacheManager) {
        return new DeathTrackerService(new ReportService(client, store, cacheManager), PROPERTIES);
    }

    @Test
    void keepsOnlyKeysAtOrAboveMinLevelThatThePlayerTookPartIn() {
        client.reports.add(report("rep1", 1_700_000_000_000L,
                List.of(
                        fight(1, "Ara-Kara", 12, List.of(5, 6)),
                        fight(2, "The Stonevault", 9, List.of(5)),     // too low
                        fight(3, "Mists of Tirna Scithe", 15, List.of(6)), // player not in it
                        fight(4, "Trash", null, List.of(5))),           // not a keystone
                new Actor(5, "Jae", "Tarren Mill"), new Actor(6, "Other", "Tarren Mill")));

        RunsResponse response = service.findRuns("jae", "tarren-mill", "EU", 10, 10, FetchContext.live());

        assertThat(response.runs()).extracting(RunsResponse.Run::fightId).containsExactly(1);
        RunsResponse.Run run = response.runs().getFirst();
        assertThat(run.dungeon()).isEqualTo("Ara-Kara");
        assertThat(run.keyLevel()).isEqualTo(12);
        assertThat(run.url()).isEqualTo("https://www.warcraftlogs.com/reports/rep1?fight=1");
        assertThat(run.startedAt()).isEqualTo(1_700_000_000_000L + 1_000L);
        assertThat(response.region()).isEqualTo("eu");
        assertThat(response.tankDeathWindowMs()).isEqualTo(20_000);
    }

    @Test
    void mapsOnlyThePlayersDeathsWithTimeIntoRunAndKillingBlow() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "Ara-Kara", 12, List.of(5, 6))),
                new Actor(5, "Jae", "Tarren Mill"), new Actor(6, "Other", "Tarren Mill")));
        client.addDeaths("rep1", 1, new FightDeaths(List.of(
                new DeathEntry(5, "Jae", 1_000 + 200_500, null),
                new DeathEntry(6, "Other", 1_000 + 50_000, new KillingBlow("Something", 1)),
                new DeathEntry(5, "Jae", 1_000 + 83_400, new KillingBlow("Shadow Bolt", 12345))), Set.of()));

        List<RunsResponse.Death> deaths = service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live())
                .runs().getFirst().deaths();

        assertThat(deaths).containsExactly(
                new RunsResponse.Death("1:23", 83_400, "Shadow Bolt", 12345, null),
                new RunsResponse.Death("3:20", 200_500, "unknown", null, null));
    }

    @Test
    void flagsDeathsWithinTheWindowAfterATankDeath() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "Ara-Kara", 12, List.of(5, 6, 7))),
                new Actor(5, "Jae", null), new Actor(6, "Tanky", null), new Actor(7, "Healy", null)));
        client.addDeaths("rep1", 1, new FightDeaths(List.of(
                new DeathEntry(6, "Tanky", 1_000 + 60_000, null),
                new DeathEntry(5, "Jae", 1_000 + 65_000, new KillingBlow("Melee", 1)),   // 5s after the tank: flagged
                new DeathEntry(5, "Jae", 1_000 + 90_000, new KillingBlow("Cleave", 2)),  // 30s after: counts
                new DeathEntry(7, "Healy", 1_000 + 200_000, null),                      // healers don't matter
                new DeathEntry(5, "Jae", 1_000 + 205_000, new KillingBlow("Bolt", 3))),
                Set.of(6)));

        List<RunsResponse.Death> deaths = service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live())
                .runs().getFirst().deaths();

        assertThat(deaths).extracting(RunsResponse.Death::afterTankDeath).containsExactly(
                new RunsResponse.TankDeath("Tanky", "1:00"), null, null);
    }

    @Test
    void theTanksOwnDeathIsNeverExcused() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "Ara-Kara", 12, List.of(5, 6))),
                new Actor(5, "Jae", null), new Actor(6, "Other", null)));
        client.addDeaths("rep1", 1, new FightDeaths(List.of(
                new DeathEntry(5, "Jae", 1_000 + 60_000, null)), Set.of(5)));

        assertThat(service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live()).runs().getFirst().deaths())
                .extracting(RunsResponse.Death::afterTankDeath).containsExactly((RunsResponse.TankDeath) null);
    }

    @Test
    void fallsBackToSpecsWhenRolesAreUnknown() {
        Fight fight = new Fight(1, "Ara-Kara", 1, 12, 0L, 1L, List.of(5, 6, 7),
                List.of("Fire", "Protection", "Warrior-Vengeance"), true, 1);

        assertThat(DeathTrackerService.tankIds(fight, new FightDeaths(List.of(), Set.of()))).containsExactlyInAnyOrder(6, 7);
        assertThat(DeathTrackerService.tankIds(fight, new FightDeaths(List.of(), Set.of(9)))).containsExactly(9);
    }

    @Test
    void fetchesTheDeathsOfAllRunsOfAReportInOneRequest() {
        client.reports.add(report("rep1", 0L,
                List.of(fight(1, "A", 12, List.of(5)), fight(2, "B", 12, List.of(5)), fight(3, "C", 12, List.of(5))),
                new Actor(5, "Jae", null)));

        assertThat(service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live()).runs()).hasSize(3);
        assertThat(client.deathCalls).containsExactly(List.of(1, 2, 3));
    }

    @Test
    void storedReportsAndDeathsAreNotFetchedAgainAfterARestart() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "A", 12, List.of(5))), new Actor(5, "Jae", null)));
        service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live());

        // A new service with an empty in-memory cache but the same store, like after a restart.
        newService(new ConcurrentMapCacheManager()).findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live());

        assertThat(client.listCalls).hasSize(2);
        assertThat(client.reportCalls).hasSize(1);
        assertThat(client.deathCalls).hasSize(1);
    }

    @Test
    void aReportThatGrewSinceIsFetchedAgain() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "A", 12, List.of(5))), new Actor(5, "Jae", null)));
        service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live());

        // Live logging: the report now has a later end time and a new fight.
        client.reports.set(0, new Report("rep1", 0L, 5_000_000L, null,
                List.of(fight(1, "A", 12, List.of(5)), fight(2, "B", 12, List.of(5))),
                new MasterData(List.of(new Actor(5, "Jae", null)))));
        RunsResponse response = newService(new ConcurrentMapCacheManager()).findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live());

        assertThat(response.runs()).hasSize(2);
        assertThat(client.reportCalls).hasSize(2);
        assertThat(client.deathCalls).containsExactly(List.of(1), List.of(1, 2));
    }

    @Test
    void fallsBackToStoredDataWhenRateLimited() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "A", 12, List.of(5))), new Actor(5, "Jae", null)));
        service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live());

        client.reports.addFirst(report("rep2", 10_000_000L, List.of(fight(1, "B", 12, List.of(5))), new Actor(5, "Jae", null)));
        client.failure = HttpClientErrorException.create(HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests",
                HttpHeaders.EMPTY, new byte[0], null);
        RunsResponse response = newService(new ConcurrentMapCacheManager())
                .findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live());

        assertThat(response.runs()).extracting(RunsResponse.Run::reportCode).containsExactly("rep1");
        assertThat(response.notice().reason()).isEqualTo(DataNotice.Reason.RATE_LIMITED);
    }

    @Test
    void storedOnlyAnswersWithoutCallingWarcraftLogs() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "A", 12, List.of(5))), new Actor(5, "Jae", null)));
        assertThatThrownBy(() -> service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.storedOnly()))
                .isInstanceOf(NoStoredDataException.class);

        service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live());
        int calls = client.totalCalls();
        RunsResponse response = newService(new ConcurrentMapCacheManager())
                .findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.storedOnly());

        assertThat(response.runs()).hasSize(1);
        assertThat(response.notice().reason()).isEqualTo(DataNotice.Reason.STORED_ONLY);
        assertThat(client.totalCalls()).isEqualTo(calls);
    }

    @Test
    void reusesTheCachedReportListForSmallerRequests() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "A", 12, List.of(5))), new Actor(5, "Jae", null)));

        service.findRuns("Jae", "tarren-mill", "eu", 10, 25, FetchContext.live());
        service.findRuns("Jae", "tarren-mill", "eu", 10, 5, FetchContext.live());
        service.findRuns("Jae", "tarren-mill", "eu", 2, 25, FetchContext.live());

        assertThat(client.listCalls).containsExactly("limit=25,page=1");
    }

    @Test
    void returnsEmptyDeathListForCleanRuns() {
        client.reports.add(report("rep1", 0L, List.of(fight(1, "Ara-Kara", 12, List.of(5))), new Actor(5, "Jae", "")));

        assertThat(service.findRuns("Jae", "tarren-mill", "eu", 10, 10, FetchContext.live()).runs().getFirst().deaths()).isEmpty();
    }

    @Test
    void ignoresSameNamedPlayerFromAnotherRealm() {
        Report report = report("rep1", 0L, List.of(),
                new Actor(5, "Jae", "Tarren Mill"), new Actor(7, "Jae", "Kazzak"), new Actor(8, "JAE", null));

        assertThat(DeathTrackerService.playerActorIds(report, "jae", "tarren-mill")).isEqualTo(Set.of(5, 8));
    }

    @Test
    void sortsRunsNewestFirst() {
        client.reports.add(report("old", 1_000_000L, List.of(fight(1, "A", 10, List.of(5))), new Actor(5, "Jae", null)));
        client.reports.add(report("new", 9_000_000L, List.of(fight(1, "B", 10, List.of(5))), new Actor(5, "Jae", null)));

        assertThat(service.findRuns("Jae", "tarren-mill", "eu", 2, 10, FetchContext.live()).runs())
                .extracting(RunsResponse.Run::reportCode)
                .containsExactly("new", "old");
    }

    @Test
    void propagatesCharacterNotFound() {
        client.notFound = true;

        assertThatThrownBy(() -> service.findRuns("Nobody", "tarren-mill", "eu", 10, 10, FetchContext.live()))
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
        Fight fight = new Fight(1, "Ara-Kara", 1, 12, 0L, 1_000L, List.of(5), null, kill, bonus);

        assertThat(DeathTrackerService.status(fight)).isEqualTo(expectedStatus);
        assertThat(DeathTrackerService.upgrades(fight)).isEqualTo(expectedUpgrades);
    }

    private static Report report(String code, long startTime, List<Fight> fights, Actor... actors) {
        return new Report(code, startTime, startTime + 4_000_000L, null, fights, new MasterData(List.of(actors)));
    }

    private static Fight fight(int id, String name, Integer keyLevel, List<Integer> players) {
        return new Fight(id, name, 1, keyLevel, 1_000L, 1_801_000L, players, null, true, 1);
    }
}
