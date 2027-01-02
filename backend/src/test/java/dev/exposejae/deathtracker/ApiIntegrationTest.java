package dev.exposejae.deathtracker;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.status;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Full-stack test: real Spring context, OAuth2 + GraphQL client, Flyway and an in-memory H2 database,
 * but Warcraft Logs is faked by WireMock.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiIntegrationTest {

    static final WireMockServer wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());

    static {
        wireMock.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.client.registration.wcl.client-id", () -> "test-client-id");
        registry.add("spring.security.oauth2.client.registration.wcl.client-secret", () -> "test-client-secret");
        registry.add("spring.security.oauth2.client.provider.wcl.token-uri", () -> wireMock.baseUrl() + "/oauth/token");
        registry.add("wcl.api-url", () -> wireMock.baseUrl() + "/api/v2/client");
        // In-memory database, kept alive for the whole test run (DB_CLOSE_DELAY=-1).
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:death-tracker-test;DB_CLOSE_DELAY=-1");
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    CacheManager cacheManager;

    @Autowired
    JdbcClient jdbcClient;

    @BeforeEach
    void setUp() {
        clearMemoryCaches();
        jdbcClient.sql("delete from fight_deaths").update();
        jdbcClient.sql("delete from report").update();
        jdbcClient.sql("delete from snapshot").update();
        wireMock.resetAll();

        wireMock.stubFor(post(urlEqualTo("/oauth/token")).willReturn(okJson("""
                {"access_token": "test-token", "token_type": "Bearer", "expires_in": 3600}
                """)));

        stubQuery("RecentReportList", """
                {"data": {"characterData": {"character": {"recentReports": {
                  "data": [{"code": "abc123", "startTime": 1700000000000, "endTime": 1700004000000, "zone": {"id": 39}}],
                  "has_more_pages": false
                }}}}}
                """);

        stubQuery("ReportDetails", """
                {"data": {"reportData": {"r0": {
                  "code": "abc123",
                  "startTime": 1700000000000,
                  "endTime": 1700004000000,
                  "zone": {"id": 39},
                  "fights": [
                    {"id": 1, "name": "Ara-Kara, City of Echoes", "encounterID": 101, "keystoneLevel": 12,
                     "kill": true, "keystoneBonus": 2,
                     "startTime": 1000, "endTime": 1801000, "friendlyPlayers": [5, 6, 7]},
                    {"id": 2, "name": "The Stonevault", "encounterID": 102, "keystoneLevel": 8,
                     "kill": true, "keystoneBonus": 1,
                     "startTime": 2000000, "endTime": 3000000, "friendlyPlayers": [5]}
                  ],
                  "masterData": {"actors": [
                    {"id": 5, "name": "Jae", "server": "Tarren Mill"},
                    {"id": 6, "name": "Other", "server": "Tarren Mill"},
                    {"id": 7, "name": "Tanky", "server": "Tarren Mill"}
                  ]}
                }}}}
                """);

        stubQuery("FightDeaths", """
                {"data": {"reportData": {"report": {
                  "d1": {"data": {"entries": [
                    {"id": 5, "name": "Jae", "timestamp": 84000, "killingBlow": {"name": "Shadow Bolt", "guid": 12345}},
                    {"id": 6, "name": "Other", "timestamp": 90000, "killingBlow": {"name": "Cleave", "guid": 1}},
                    {"id": 7, "name": "Tanky", "timestamp": 300000, "killingBlow": {"name": "Smash", "guid": 2}},
                    {"id": 5, "name": "Jae", "timestamp": 305000, "killingBlow": {"name": "Melee", "guid": 1}}
                  ]}},
                  "p1": {"data": {"playerDetails": {"tanks": [{"id": 7, "name": "Tanky"}], "healers": [], "dps": []}}}
                }}}}
                """);

        stubQuery("SeasonZones", """
                {"data": {"worldData": {"zones": [
                  {"id": 38, "name": "Mythic+ Season 1", "frozen": true, "encounters": [{"id": 90, "name": "Old"}]},
                  {"id": 39, "name": "Mythic+ Season 2", "frozen": false, "encounters": [
                    {"id": 101, "name": "Ara-Kara, City of Echoes"}, {"id": 102, "name": "The Stonevault"}]},
                  {"id": 40, "name": "Some Raid", "frozen": false, "encounters": [{"id": 3000, "name": "Boss"}]}
                ]}}}
                """);
    }

    @Test
    void returnsRunsWithThePlayersDeaths() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs").param("minKeyLevel", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.character").value("Jae"))
                .andExpect(jsonPath("$.tankDeathWindowMs").value(20_000))
                .andExpect(jsonPath("$.runs.length()").value(1))
                .andExpect(jsonPath("$.runs[0].dungeon").value("Ara-Kara, City of Echoes"))
                .andExpect(jsonPath("$.runs[0].keyLevel").value(12))
                .andExpect(jsonPath("$.runs[0].durationMs").value(1_800_000))
                .andExpect(jsonPath("$.runs[0].status").value("TIMED"))
                .andExpect(jsonPath("$.runs[0].upgrades").value(2))
                .andExpect(jsonPath("$.runs[0].url").value("https://www.warcraftlogs.com/reports/abc123?fight=1"))
                .andExpect(jsonPath("$.runs[0].deaths.length()").value(2))
                .andExpect(jsonPath("$.runs[0].deaths[0].time").value("1:23"))
                .andExpect(jsonPath("$.runs[0].deaths[0].killingBlow").value("Shadow Bolt"))
                .andExpect(jsonPath("$.runs[0].deaths[0].abilityId").value(12345))
                .andExpect(jsonPath("$.runs[0].deaths[0].afterTankDeath").isEmpty())
                .andExpect(jsonPath("$.runs[0].deaths[1].time").value("5:04"))
                .andExpect(jsonPath("$.runs[0].deaths[1].afterTankDeath.tank").value("Tanky"))
                .andExpect(jsonPath("$.runs[0].deaths[1].afterTankDeath.time").value("4:59"));
    }

    @Test
    void cachesInMemoryAndPersistsFinishedReports() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs")).andExpect(status().isOk());
        mockMvc.perform(get("/api/characters/eu/tarren-mill/jae/runs")).andExpect(status().isOk());
        // Fewer reports than the cached list holds: no new list request.
        mockMvc.perform(get("/api/characters/eu/tarren-mill/jae/runs").param("limit", "5")).andExpect(status().isOk());

        assertRequests("RecentReportList", 1);
        assertRequests("ReportDetails", 1);
        assertRequests("FightDeaths", 1);

        // Like a restart: the in-memory caches are gone, the database is not.
        clearMemoryCaches();
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runs[0].deaths.length()").value(2));

        assertRequests("RecentReportList", 2);
        assertRequests("ReportDetails", 1);
        assertRequests("FightDeaths", 1);
    }

    @Test
    void computesResilienceOfTheCurrentSeason() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/resilience").param("timeZone", "Europe/Paris"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.season.zoneId").value(39))
                .andExpect(jsonPath("$.season.name").value("Mythic+ Season 2"))
                .andExpect(jsonPath("$.timeZone").value("Europe/Paris"))
                .andExpect(jsonPath("$.resilience").value(8))
                .andExpect(jsonPath("$.keysCounted").value(2))
                .andExpect(jsonPath("$.reportsScanned").value(1))
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(jsonPath("$.dungeons[0].bestTimedLevel").value(12))
                .andExpect(jsonPath("$.dungeons[1].bestTimedLevel").value(8))
                .andExpect(jsonPath("$.levels[0].level").value(8))
                .andExpect(jsonPath("$.levels[0].keysPlayed").value(2))
                .andExpect(jsonPath("$.nextLevel.level").value(9))
                .andExpect(jsonPath("$.nextLevel.missing[0].name").value("The Stonevault"));

        // Deaths are not needed for resilience.
        assertRequests("FightDeaths", 0);
    }

    @Test
    void servesStoredDataWhenWarcraftLogsIsRateLimited() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs")).andExpect(status().isOk());
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/resilience")).andExpect(status().isOk());
        clearMemoryCaches();
        rateLimitEverything();

        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notice.reason").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.runs.length()").value(1))
                .andExpect(jsonPath("$.runs[0].deaths.length()").value(2));
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/resilience"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notice.reason").value("RATE_LIMITED"))
                .andExpect(jsonPath("$.resilience").value(8));
    }

    @Test
    void reportsTheRateLimitWhenNothingIsStored() throws Exception {
        rateLimitEverything();

        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.title").value("Rate limited"));
    }

    @Test
    void storedOnlyNeverCallsWarcraftLogs() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs").param("storedOnly", "true"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("No stored data"));
        assertRequests("RecentReportList", 0);

        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs")).andExpect(status().isOk());
        clearMemoryCaches();
        wireMock.resetRequests();

        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs").param("storedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notice.reason").value("STORED_ONLY"))
                .andExpect(jsonPath("$.runs[0].deaths.length()").value(2));
        wireMock.verify(0, postRequestedFor(urlEqualTo("/api/v2/client")));
    }

    @Test
    void rateLimitIsPiggybackedOnRegularQueries() throws Exception {
        stubQuery("RecentReportList", """
                {"data": {
                  "rateLimitData": {"limitPerHour": 3600, "pointsSpentThisHour": 123.5, "pointsResetIn": 600},
                  "characterData": {"character": {"recentReports": {"data": [], "has_more_pages": false}}}
                }}
                """);
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs")).andExpect(status().isOk());

        mockMvc.perform(get("/api/rate-limit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limitPerHour").value(3600))
                .andExpect(jsonPath("$.pointsSpentThisHour").value(123.5))
                .andExpect(jsonPath("$.resetsAt").isNumber());
        assertRequests("RateLimit", 0);
    }

    @Test
    void rejectsUnknownTimeZone() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/resilience").param("timeZone", "Mars/Olympus"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returns404WhenCharacterDoesNotExist() throws Exception {
        wireMock.stubFor(post(urlEqualTo("/api/v2/client"))
                .atPriority(1)
                .withRequestBody(matchingJsonPath("$.variables.name", equalTo("nobody")))
                .willReturn(okJson("""
                        {"data": {"characterData": {"character": null}}}
                        """)));

        mockMvc.perform(get("/api/characters/eu/tarren-mill/Nobody/runs"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Character not found"));
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        mockMvc.perform(get("/api/characters/xx/tarren-mill/Jae/runs"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs").param("limit", "500"))
                .andExpect(status().isBadRequest());
    }

    /** Every Warcraft Logs query now answers HTTP 429, like when the hourly point budget is spent. */
    private static void rateLimitEverything() {
        wireMock.stubFor(post(urlEqualTo("/api/v2/client"))
                .atPriority(1)
                .willReturn(status(429).withBody("Too Many Requests")));
    }

    private void clearMemoryCaches() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    private static void stubQuery(String operationName, String json) {
        wireMock.stubFor(post(urlEqualTo("/api/v2/client"))
                .withHeader("Authorization", equalTo("Bearer test-token"))
                .withRequestBody(matchingJsonPath("$.query", containing("query " + operationName)))
                .willReturn(okJson(json)));
    }

    private static void assertRequests(String operationName, int count) {
        RequestPatternBuilder requests = postRequestedFor(urlEqualTo("/api/v2/client"))
                .withRequestBody(matchingJsonPath("$.query", containing("query " + operationName)));
        wireMock.verify(count, requests);
    }
}
