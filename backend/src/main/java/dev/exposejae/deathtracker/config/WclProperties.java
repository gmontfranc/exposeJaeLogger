package dev.exposejae.deathtracker.config;

import java.time.Duration;
import java.time.LocalDate;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Type-safe binding of the {@code wcl.*} properties from application.yml.
 *
 * @param apiUrl          Warcraft Logs v2 GraphQL endpoint (client API)
 * @param registrationId  id of the Spring Security OAuth2 client registration holding the credentials
 * @param tankDeathWindow a player death this soon after a tank death is attributed to the tank dying
 * @param season          how to find the current Mythic+ season for the resilience tab
 */
@ConfigurationProperties("wcl")
public record WclProperties(
        @DefaultValue("https://www.warcraftlogs.com/api/v2/client") String apiUrl,
        @DefaultValue("wcl") String registrationId,
        @DefaultValue("20s") Duration tankDeathWindow,
        @DefaultValue Season season) {

    /**
     * @param zoneId     Warcraft Logs zone of the season (e.g. "Mythic+ Season 2"); auto-detected when null
     * @param start      first day of the season; reports older than that are not scanned. Optional
     * @param maxReports   upper bound on how many recent reports a season scan may read
     * @param dayStartHour hour (0-23, user time) at which a new day starts when counting days played, so a
     *                     late-night session that crosses midnight counts as a single day
     */
    public record Season(Integer zoneId, LocalDate start, @DefaultValue("300") int maxReports,
                         @DefaultValue("6") int dayStartHour) {
    }
}
