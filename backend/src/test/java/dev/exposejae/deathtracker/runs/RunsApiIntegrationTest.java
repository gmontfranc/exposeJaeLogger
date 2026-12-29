package dev.exposejae.deathtracker.runs;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Full-stack test: real Spring context, real OAuth2 + GraphQL client, but Warcraft Logs is faked by WireMock.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RunsApiIntegrationTest {

    static final WireMockServer wireMock = new WireMockServer(WireMockConfiguration.options().dynamicPort());

    static {
        wireMock.start();
    }

    @DynamicPropertySource
    static void warcraftLogsProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.client.registration.wcl.client-id", () -> "test-client-id");
        registry.add("spring.security.oauth2.client.registration.wcl.client-secret", () -> "test-client-secret");
        registry.add("spring.security.oauth2.client.provider.wcl.token-uri", () -> wireMock.baseUrl() + "/oauth/token");
        registry.add("wcl.api-url", () -> wireMock.baseUrl() + "/api/v2/client");
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
        wireMock.resetAll();

        wireMock.stubFor(post(urlEqualTo("/oauth/token")).willReturn(okJson("""
                {"access_token": "test-token", "token_type": "Bearer", "expires_in": 3600}
                """)));

        wireMock.stubFor(post(urlEqualTo("/api/v2/client"))
                .withHeader("Authorization", equalTo("Bearer test-token"))
                .withRequestBody(matchingJsonPath("$.query", containing("recentReports")))
                .willReturn(okJson("""
                        {"data": {"characterData": {"character": {"recentReports": {"data": [{
                          "code": "abc123",
                          "startTime": 1700000000000,
                          "fights": [
                            {"id": 1, "name": "Ara-Kara, City of Echoes", "keystoneLevel": 12,
                             "kill": true, "keystoneBonus": 2,
                             "startTime": 1000, "endTime": 1801000, "friendlyPlayers": [5, 6]},
                            {"id": 2, "name": "The Stonevault", "keystoneLevel": 8,
                             "startTime": 2000000, "endTime": 3000000, "friendlyPlayers": [5]}
                          ],
                          "masterData": {"actors": [
                            {"id": 5, "name": "Jae", "server": "Tarren Mill"},
                            {"id": 6, "name": "Other", "server": "Tarren Mill"}
                          ]}
                        }]}}}}}
                        """)));

        wireMock.stubFor(post(urlEqualTo("/api/v2/client"))
                .withHeader("Authorization", equalTo("Bearer test-token"))
                .withRequestBody(matchingJsonPath("$.query", containing("dataType: Deaths")))
                .willReturn(okJson("""
                        {"data": {"reportData": {"report": {"table": {"data": {"entries": [
                          {"id": 5, "name": "Jae", "timestamp": 84000, "killingBlow": {"name": "Shadow Bolt", "guid": 12345}},
                          {"id": 6, "name": "Other", "timestamp": 90000, "killingBlow": {"name": "Cleave", "guid": 1}}
                        ]}}}}}}
                        """)));
    }

    @Test
    void returnsRunsWithThePlayersDeaths() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs").param("minKeyLevel", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.character").value("Jae"))
                .andExpect(jsonPath("$.runs.length()").value(1))
                .andExpect(jsonPath("$.runs[0].dungeon").value("Ara-Kara, City of Echoes"))
                .andExpect(jsonPath("$.runs[0].keyLevel").value(12))
                .andExpect(jsonPath("$.runs[0].durationMs").value(1_800_000))
                .andExpect(jsonPath("$.runs[0].status").value("TIMED"))
                .andExpect(jsonPath("$.runs[0].upgrades").value(2))
                .andExpect(jsonPath("$.runs[0].url").value("https://www.warcraftlogs.com/reports/abc123?fight=1"))
                .andExpect(jsonPath("$.runs[0].deaths.length()").value(1))
                .andExpect(jsonPath("$.runs[0].deaths[0].time").value("1:23"))
                .andExpect(jsonPath("$.runs[0].deaths[0].killingBlow").value("Shadow Bolt"))
                .andExpect(jsonPath("$.runs[0].deaths[0].abilityId").value(12345));
    }

    @Test
    void cachesWarcraftLogsResponses() throws Exception {
        mockMvc.perform(get("/api/characters/eu/tarren-mill/Jae/runs")).andExpect(status().isOk());
        mockMvc.perform(get("/api/characters/eu/tarren-mill/jae/runs")).andExpect(status().isOk());

        wireMock.verify(1, postRequestedFor(urlEqualTo("/api/v2/client"))
                .withRequestBody(matchingJsonPath("$.query", containing("recentReports"))));
        wireMock.verify(1, postRequestedFor(urlEqualTo("/api/v2/client"))
                .withRequestBody(matchingJsonPath("$.query", containing("dataType: Deaths"))));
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
}
