package dev.exposejae.deathtracker.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.graphql.client.HttpSyncGraphQlClient;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.client.RestClient;

/**
 * Wires the GraphQL client used to talk to Warcraft Logs.
 * <pre>
 *  HttpSyncGraphQlClient ──► RestClient ──► OAuth2BearerTokenInterceptor ──► https://www.warcraftlogs.com/api/v2/client
 *                                                  │
 *                                                  └─► AuthorizedClientManager ──► POST /oauth/token (client_credentials)
 * </pre>
 */
@Configuration(proxyBeanMethods = false)
public class WarcraftLogsClientConfig {

    @Bean
    OAuth2AuthorizedClientService oAuth2AuthorizedClientService(ClientRegistrationRepository clientRegistrations) {
        return new InMemoryOAuth2AuthorizedClientService(clientRegistrations);
    }

    @Bean
    HttpSyncGraphQlClient warcraftLogsGraphQlClient(RestClient.Builder restClientBuilder,
                                                    ClientRegistrationRepository clientRegistrations,
                                                    OAuth2AuthorizedClientService authorizedClientService,
                                                    WclProperties properties) {
        // "Service" flavour of the manager: works outside of an HTTP request (no servlet request needed).
        var authorizedClientManager =
                new AuthorizedClientServiceOAuth2AuthorizedClientManager(clientRegistrations, authorizedClientService);
        authorizedClientManager.setAuthorizedClientProvider(
                OAuth2AuthorizedClientProviderBuilder.builder().clientCredentials().build());

        // The RestClient.Builder injected by Spring Boot is pre-configured with Boot's Jackson ObjectMapper.
        RestClient.Builder builder = restClientBuilder.requestInterceptor(
                new OAuth2BearerTokenInterceptor(authorizedClientManager, properties.registrationId()));

        return HttpSyncGraphQlClient.builder(builder)
                .url(properties.apiUrl())
                .build();
    }
}
