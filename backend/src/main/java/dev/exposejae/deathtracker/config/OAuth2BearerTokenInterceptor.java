package dev.exposejae.deathtracker.config;

import java.io.IOException;

import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;

/**
 * Adds {@code Authorization: Bearer <token>} to every outgoing request.
 * <p>
 * The {@link OAuth2AuthorizedClientManager} performs the client_credentials grant on first use,
 * keeps the token in memory and transparently fetches a new one when it is about to expire.
 * Spring Security 6.4+ also ships {@code OAuth2ClientHttpRequestInterceptor}, which does the same;
 * this hand-written version keeps the mechanics visible for learning purposes.
 */
class OAuth2BearerTokenInterceptor implements ClientHttpRequestInterceptor {

    /** Our app authenticates as itself (no end user), so a fixed principal name is enough. */
    private static final String PRINCIPAL = "death-tracker";

    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final String registrationId;

    OAuth2BearerTokenInterceptor(OAuth2AuthorizedClientManager authorizedClientManager, String registrationId) {
        this.authorizedClientManager = authorizedClientManager;
        this.registrationId = registrationId;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        OAuth2AuthorizeRequest authorizeRequest = OAuth2AuthorizeRequest
                .withClientRegistrationId(registrationId)
                .principal(PRINCIPAL)
                .build();
        OAuth2AuthorizedClient client = authorizedClientManager.authorize(authorizeRequest);
        if (client == null) {
            throw new IllegalStateException("Could not obtain an access token for registration '" + registrationId + "'");
        }
        request.getHeaders().setBearerAuth(client.getAccessToken().getTokenValue());
        return execution.execute(request, body);
    }
}
