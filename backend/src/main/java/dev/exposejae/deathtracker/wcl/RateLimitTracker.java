package dev.exposejae.deathtracker.wcl;

import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.stereotype.Component;

/**
 * Remembers the latest Warcraft Logs point budget we saw. Every query we send also asks for
 * {@code rateLimitData}, so the budget is usually known without spending a request just for it.
 */
@Component
public class RateLimitTracker {

    private final AtomicReference<RateLimit> last = new AtomicReference<>();
    private final Clock clock;

    public RateLimitTracker() {
        this(Clock.systemUTC());
    }

    RateLimitTracker(Clock clock) {
        this.clock = clock;
    }

    /** Records the {@code rateLimitData} of a response; a missing value (e.g. in tests) is ignored. */
    public void record(WclModel.RateLimitData data) {
        if (data == null || data.limitPerHour() == null || data.pointsSpentThisHour() == null) {
            return;
        }
        long now = clock.millis();
        long resetIn = data.pointsResetIn() == null ? 0 : data.pointsResetIn() * 1000L;
        last.set(new RateLimit(data.limitPerHour(), data.pointsSpentThisHour(), now + resetIn, now));
    }

    public Optional<RateLimit> last() {
        return Optional.ofNullable(last.get());
    }

    public long now() {
        return clock.millis();
    }

    /**
     * @param resetsAt   epoch millis when the hourly budget resets
     * @param observedAt epoch millis when Warcraft Logs reported these numbers
     */
    public record RateLimit(int limitPerHour, double pointsSpentThisHour, long resetsAt, long observedAt) {
    }
}
