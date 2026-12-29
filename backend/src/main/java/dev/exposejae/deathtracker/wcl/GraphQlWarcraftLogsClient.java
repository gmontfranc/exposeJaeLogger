package dev.exposejae.deathtracker.wcl;

import java.util.List;
import java.util.stream.Collectors;

import dev.exposejae.deathtracker.config.CacheConfig;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.graphql.ResponseError;
import org.springframework.graphql.client.ClientGraphQlResponse;
import org.springframework.graphql.client.ClientResponseField;
import org.springframework.graphql.client.GraphQlClient;
import org.springframework.stereotype.Component;

/**
 * {@link WarcraftLogsClient} backed by Spring for GraphQL's {@code HttpSyncGraphQlClient}.
 * Results are cached (see {@link CacheConfig}) because the API is rate-limited.
 */
@Component
public class GraphQlWarcraftLogsClient implements WarcraftLogsClient {

    static final String RECENT_REPORTS_QUERY = """
            query RecentReports($name: String!, $realm: String!, $region: String!, $limit: Int!) {
              characterData {
                character(name: $name, serverSlug: $realm, serverRegion: $region) {
                  recentReports(limit: $limit) {
                    data {
                      code
                      startTime
                      fights { id name keystoneLevel keystoneBonus kill startTime endTime friendlyPlayers }
                      masterData { actors(type: "Player") { id name server } }
                    }
                  }
                }
              }
            }
            """;

    static final String DEATHS_QUERY = """
            query Deaths($code: String!, $fights: [Int]!) {
              reportData {
                report(code: $code) {
                  table(dataType: Deaths, fightIDs: $fights)
                }
              }
            }
            """;

    private final GraphQlClient graphQlClient;

    public GraphQlWarcraftLogsClient(GraphQlClient graphQlClient) {
        this.graphQlClient = graphQlClient;
    }

    @Override
    @Cacheable(cacheNames = CacheConfig.RECENT_REPORTS)
    public List<WclModel.Report> recentReports(String name, String realmSlug, String region, int limit) {
        ClientGraphQlResponse response = graphQlClient.document(RECENT_REPORTS_QUERY)
                .variable("name", name)
                .variable("realm", realmSlug)
                .variable("region", region)
                .variable("limit", limit)
                .executeSync();

        ClientResponseField field = response.field("characterData.character");
        if (field.getValue() == null) {
            failOnErrors(response.getErrors());
            throw new CharacterNotFoundException(name, realmSlug, region);
        }
        WclModel.WclCharacter character = field.toEntity(WclModel.WclCharacter.class);
        if (character == null || character.recentReports() == null || character.recentReports().data() == null) {
            return List.of();
        }
        return character.recentReports().data();
    }

    @Override
    @Cacheable(cacheNames = CacheConfig.DEATH_TABLES)
    public List<WclModel.DeathEntry> deaths(String reportCode, int fightId) {
        ClientGraphQlResponse response = graphQlClient.document(DEATHS_QUERY)
                .variable("code", reportCode)
                .variable("fights", List.of(fightId))
                .executeSync();

        // `table` is a JSON scalar: GraphQL sees an opaque value, Jackson maps it onto our records.
        ClientResponseField field = response.field("reportData.report.table");
        if (field.getValue() == null) {
            failOnErrors(response.getErrors());
            return List.of();
        }
        WclModel.DeathsTable table = field.toEntity(WclModel.DeathsTable.class);
        if (table == null || table.data() == null || table.data().entries() == null) {
            return List.of();
        }
        return table.data().entries();
    }

    private static void failOnErrors(List<ResponseError> errors) {
        if (!errors.isEmpty()) {
            String messages = errors.stream().map(ResponseError::getMessage).collect(Collectors.joining("; "));
            throw new WarcraftLogsApiException("Warcraft Logs returned errors: " + messages);
        }
    }
}
