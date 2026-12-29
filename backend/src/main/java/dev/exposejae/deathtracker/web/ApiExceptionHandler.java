package dev.exposejae.deathtracker.web;

import dev.exposejae.deathtracker.wcl.CharacterNotFoundException;
import dev.exposejae.deathtracker.wcl.WarcraftLogsApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.graphql.client.GraphQlClientException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns exceptions into RFC 9457 "problem details" JSON. Extending {@link ResponseEntityExceptionHandler}
 * keeps Spring's default handling (e.g. 400 for validation errors) in the same format.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(CharacterNotFoundException.class)
    ProblemDetail characterNotFound(CharacterNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Character not found");
        return problem;
    }

    @ExceptionHandler(OAuth2AuthorizationException.class)
    ProblemDetail authorizationFailed(OAuth2AuthorizationException e) {
        log.error("Could not obtain a Warcraft Logs access token", e);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "Could not authenticate against Warcraft Logs. Check WCL_CLIENT_ID / WCL_CLIENT_SECRET.");
        problem.setTitle("Warcraft Logs authentication failed");
        return problem;
    }

    @ExceptionHandler({WarcraftLogsApiException.class, GraphQlClientException.class, RestClientException.class})
    ProblemDetail upstreamFailure(RuntimeException e) {
        if (hasCause(e, HttpClientErrorException.TooManyRequests.class)) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                    "Warcraft Logs rate limit reached, please try again later.");
            problem.setTitle("Rate limited");
            return problem;
        }
        log.warn("Warcraft Logs call failed", e);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
        problem.setTitle("Warcraft Logs request failed");
        return problem;
    }

    private static boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return true;
            }
        }
        return false;
    }
}
