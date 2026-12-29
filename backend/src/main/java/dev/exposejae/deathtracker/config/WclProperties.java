package dev.exposejae.deathtracker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Type-safe binding of the {@code wcl.*} properties from application.yml.
 *
 * @param apiUrl         Warcraft Logs v2 GraphQL endpoint (client API)
 * @param registrationId id of the Spring Security OAuth2 client registration holding the credentials
 */
@ConfigurationProperties("wcl")
public record WclProperties(
        @DefaultValue("https://www.warcraftlogs.com/api/v2/client") String apiUrl,
        @DefaultValue("wcl") String registrationId) {
}
