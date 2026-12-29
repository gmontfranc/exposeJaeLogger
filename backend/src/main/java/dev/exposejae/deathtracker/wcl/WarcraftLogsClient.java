package dev.exposejae.deathtracker.wcl;

import java.util.List;

/**
 * Port to the Warcraft Logs API. The service layer depends on this interface,
 * which makes it trivial to replace with an in-memory fake in unit tests.
 */
public interface WarcraftLogsClient {

    /**
     * @throws CharacterNotFoundException if Warcraft Logs does not know the character
     */
    List<WclModel.Report> recentReports(String name, String realmSlug, String region, int limit);

    List<WclModel.DeathEntry> deaths(String reportCode, int fightId);
}
