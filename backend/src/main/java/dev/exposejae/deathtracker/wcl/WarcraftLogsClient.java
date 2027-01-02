package dev.exposejae.deathtracker.wcl;

import java.util.List;
import java.util.Map;

/**
 * Port to the Warcraft Logs API: one method per GraphQL query, no caching or business logic.
 * The layers above depend on this interface, which makes it trivial to fake in unit tests.
 */
public interface WarcraftLogsClient {

    /** Maximum {@code limit} accepted by {@code recentReports}. */
    int MAX_PAGE_SIZE = 100;

    /**
     * Lightweight list of the character's recent reports (code, times, zone), newest first.
     *
     * @param page 1-based page number
     * @throws CharacterNotFoundException if Warcraft Logs does not know the character
     */
    WclModel.ReportPage recentReports(String name, String realmSlug, String region, int limit, int page);

    /**
     * Fights and player actors of several reports in a single request (GraphQL aliases).
     * Reports that could not be loaded (e.g. deleted or private) are simply missing from the result.
     */
    List<WclModel.Report> reports(List<String> codes);

    /** Deaths table and tank actor ids of several fights of one report, in a single request. */
    Map<Integer, WclModel.FightDeaths> fightDeaths(String reportCode, List<Integer> fightIds);

    /** All rankings zones known to Warcraft Logs (raids and Mythic+ seasons). */
    List<WclModel.Zone> zones();

    /** The API key's point budget for the current hour (a tiny query of its own). */
    WclModel.RateLimitData rateLimit();
}
