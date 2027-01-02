package dev.exposejae.deathtracker.web;

import java.time.Duration;

import dev.exposejae.deathtracker.reports.FetchContext;
import dev.exposejae.deathtracker.wcl.RateLimitTracker;
import dev.exposejae.deathtracker.wcl.WarcraftLogsClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Warcraft Logs point budget, for the small indicator in the UI header.
 * <p>
 * Every query we already send piggybacks {@code rateLimitData}, so this endpoint normally just returns the last
 * value seen. Only when that is older than {@link #MAX_AGE} does it send the (tiny) {@code RateLimit} query.
 */
@RestController
@RequestMapping("/api")
public class RateLimitController {

    static final Duration MAX_AGE = Duration.ofMinutes(5);
    private static final Logger log = LoggerFactory.getLogger(RateLimitController.class);

    private final RateLimitTracker tracker;
    private final WarcraftLogsClient client;

    public RateLimitController(RateLimitTracker tracker, WarcraftLogsClient client) {
        this.tracker = tracker;
        this.client = client;
    }

    /** 200 with the budget, or 204 when it is unknown (e.g. no credentials, Warcraft Logs down). */
    @GetMapping("/rate-limit")
    public ResponseEntity<RateLimitTracker.RateLimit> rateLimit() {
        if (tracker.last().filter(this::isFresh).isEmpty()) {
            refresh();
        }
        return tracker.last().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Synchronized so that several browser tabs polling at once cause a single Warcraft Logs call. */
    private synchronized void refresh() {
        if (tracker.last().filter(this::isFresh).isPresent()) {
            return;
        }
        try {
            tracker.record(client.rateLimit());
        } catch (RuntimeException e) {
            if (!FetchContext.isUpstreamFailure(e)) {
                throw e;
            }
            log.debug("Could not read the Warcraft Logs rate limit", e);
        }
    }

    private boolean isFresh(RateLimitTracker.RateLimit rateLimit) {
        return tracker.now() - rateLimit.observedAt() < MAX_AGE.toMillis();
    }
}
