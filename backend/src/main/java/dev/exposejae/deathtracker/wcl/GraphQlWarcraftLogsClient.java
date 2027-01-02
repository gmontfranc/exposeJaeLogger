package dev.exposejae.deathtracker.wcl;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.graphql.ResponseError;
import org.springframework.graphql.client.ClientGraphQlResponse;
import org.springframework.graphql.client.ClientResponseField;
import org.springframework.graphql.client.GraphQlClient;
import org.springframework.stereotype.Component;

/**
 * {@link WarcraftLogsClient} backed by Spring for GraphQL's {@code HttpSyncGraphQlClient}.
 * <p>
 * Several queries are built dynamically with <em>aliases</em> ({@code r0: report(...)}, {@code d12: table(...)})
 * so that one HTTP request fetches many reports or many fights at once instead of one request each.
 */
@Component
public class GraphQlWarcraftLogsClient implements WarcraftLogsClient {

    static final String RECENT_REPORTS_QUERY = """
            query RecentReportList($name: String!, $realm: String!, $region: String!, $limit: Int!, $page: Int!) {
              rateLimitData { limitPerHour pointsSpentThisHour pointsResetIn }
              characterData {
                character(name: $name, serverSlug: $realm, serverRegion: $region) {
                  recentReports(limit: $limit, page: $page) {
                    data { code startTime endTime zone { id } }
                    has_more_pages
                  }
                }
              }
            }
            """;

    static final String REPORT_FIELDS_FRAGMENT = """
            fragment ReportFields on Report {
              code
              startTime
              endTime
              zone { id }
              fights { id name encounterID keystoneLevel keystoneBonus kill startTime endTime friendlyPlayers friendlySpecs }
              masterData { actors(type: "Player") { id name server } }
            }
            """;

    static final String ZONES_QUERY = """
            query SeasonZones {
              rateLimitData { limitPerHour pointsSpentThisHour pointsResetIn }
              worldData { zones { id name frozen encounters { id name } } }
            }
            """;

    /** Asked for in every query: tells us the remaining point budget at no extra request. */
    static final String RATE_LIMIT_FIELD = "  rateLimitData { limitPerHour pointsSpentThisHour pointsResetIn }\n";

    static final String RATE_LIMIT_QUERY = "query RateLimit {\n" + RATE_LIMIT_FIELD + "}\n";

    private final GraphQlClient graphQlClient;
    private final ObjectMapper objectMapper;
    private final RateLimitTracker rateLimitTracker;

    public GraphQlWarcraftLogsClient(GraphQlClient graphQlClient, ObjectMapper objectMapper,
                                     RateLimitTracker rateLimitTracker) {
        this.graphQlClient = graphQlClient;
        this.objectMapper = objectMapper;
        this.rateLimitTracker = rateLimitTracker;
    }

    @Override
    public WclModel.ReportPage recentReports(String name, String realmSlug, String region, int limit, int page) {
        ClientGraphQlResponse response = graphQlClient.document(RECENT_REPORTS_QUERY)
                .variable("name", name)
                .variable("realm", realmSlug)
                .variable("region", region)
                .variable("limit", limit)
                .variable("page", page)
                .executeSync();
        trackRateLimit(response);

        if (response.field("characterData.character").getValue() == null) {
            failOnErrors(response.getErrors());
            throw new CharacterNotFoundException(name, realmSlug, region);
        }
        WclModel.ReportPage reportPage = response.field("characterData.character.recentReports")
                .toEntity(WclModel.ReportPage.class);
        if (reportPage == null || reportPage.data() == null) {
            return new WclModel.ReportPage(List.of(), false);
        }
        return reportPage;
    }

    @Override
    public List<WclModel.Report> reports(List<String> codes) {
        if (codes.isEmpty()) {
            return List.of();
        }
        GraphQlClient.RequestSpec request = graphQlClient.document(reportsQuery(codes.size()));
        for (int i = 0; i < codes.size(); i++) {
            request = request.variable("c" + i, codes.get(i));
        }
        ClientGraphQlResponse response = request.executeSync();
        trackRateLimit(response);

        if (response.field("reportData").getValue() == null) {
            failOnErrors(response.getErrors());
            return List.of();
        }
        return IntStream.range(0, codes.size())
                .mapToObj(i -> response.field("reportData.r" + i))
                .filter(field -> field.getValue() != null)
                .map(field -> field.toEntity(WclModel.Report.class))
                .toList();
    }

    /** {@code query ReportDetails($c0: String!, ...) { reportData { r0: report(code: $c0) { ...ReportFields } ... } }} */
    static String reportsQuery(int count) {
        String variables = IntStream.range(0, count).mapToObj(i -> "$c" + i + ": String!")
                .collect(Collectors.joining(", "));
        String aliases = IntStream.range(0, count).mapToObj(i -> "    r" + i + ": report(code: $c" + i + ") { ...ReportFields }")
                .collect(Collectors.joining("\n"));
        return "query ReportDetails(" + variables + ") {\n" + RATE_LIMIT_FIELD + "  reportData {\n" + aliases + "\n  }\n}\n"
                + REPORT_FIELDS_FRAGMENT;
    }

    @Override
    public Map<Integer, WclModel.FightDeaths> fightDeaths(String reportCode, List<Integer> fightIds) {
        if (fightIds.isEmpty()) {
            return Map.of();
        }
        ClientGraphQlResponse response = graphQlClient.document(fightDeathsQuery(fightIds))
                .variable("code", reportCode)
                .executeSync();
        trackRateLimit(response);

        ClientResponseField field = response.field("reportData.report");
        if (field.getValue() == null) {
            failOnErrors(response.getErrors());
            return Map.of();
        }
        // `table` and `playerDetails` are JSON scalars: GraphQL sees opaque values, Jackson maps them for us.
        JsonNode report = objectMapper.valueToTree(field.getValue());
        Map<Integer, WclModel.FightDeaths> result = new HashMap<>();
        for (int fightId : fightIds) {
            WclModel.DeathsTable table = objectMapper.convertValue(report.path("d" + fightId), WclModel.DeathsTable.class);
            List<WclModel.DeathEntry> entries = table == null || table.data() == null || table.data().entries() == null
                    ? List.of()
                    : table.data().entries();
            result.put(fightId, new WclModel.FightDeaths(entries, tankIds(report.path("p" + fightId))));
        }
        return result;
    }

    /**
     * Fight ids are plain integers we got from Warcraft Logs, so inlining them in the document is safe;
     * the report code stays a proper variable.
     */
    static String fightDeathsQuery(List<Integer> fightIds) {
        String fields = fightIds.stream()
                .map(id -> "      d%1$d: table(dataType: Deaths, fightIDs: [%1$d])\n      p%1$d: playerDetails(fightIDs: [%1$d])"
                        .formatted(id))
                .collect(Collectors.joining("\n"));
        return "query FightDeaths($code: String!) {\n" + RATE_LIMIT_FIELD + "  reportData {\n    report(code: $code) {\n" + fields
                + "\n    }\n  }\n}\n";
    }

    /** {@code playerDetails} looks like {@code {"data": {"playerDetails": {"tanks": [{"id": 5, ...}], ...}}}}. */
    static Set<Integer> tankIds(JsonNode playerDetails) {
        JsonNode tanks = playerDetails.path("data").path("playerDetails").path("tanks");
        if (tanks.isMissingNode()) {
            tanks = playerDetails.path("playerDetails").path("tanks");
        }
        Set<Integer> ids = new HashSet<>();
        tanks.forEach(tank -> {
            if (tank.path("id").isInt()) {
                ids.add(tank.path("id").asInt());
            }
        });
        return Set.copyOf(ids);
    }

    @Override
    public List<WclModel.Zone> zones() {
        ClientGraphQlResponse response = graphQlClient.document(ZONES_QUERY).executeSync();
        trackRateLimit(response);
        ClientResponseField field = response.field("worldData.zones");
        if (field.getValue() == null) {
            failOnErrors(response.getErrors());
            return List.of();
        }
        return field.toEntityList(WclModel.Zone.class);
    }

    @Override
    public WclModel.RateLimitData rateLimit() {
        ClientGraphQlResponse response = graphQlClient.document(RATE_LIMIT_QUERY).executeSync();
        trackRateLimit(response);
        ClientResponseField field = response.field("rateLimitData");
        if (field.getValue() == null) {
            failOnErrors(response.getErrors());
            return null;
        }
        return field.toEntity(WclModel.RateLimitData.class);
    }

    private void trackRateLimit(ClientGraphQlResponse response) {
        if (response.field("rateLimitData").getValue() != null) {
            rateLimitTracker.record(response.field("rateLimitData").toEntity(WclModel.RateLimitData.class));
        }
    }

    private static void failOnErrors(List<ResponseError> errors) {
        if (!errors.isEmpty()) {
            String messages = errors.stream().map(ResponseError::getMessage).collect(Collectors.joining("; "));
            throw new WarcraftLogsApiException("Warcraft Logs returned errors: " + messages);
        }
    }
}
