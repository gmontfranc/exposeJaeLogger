package dev.exposejae.deathtracker.reports;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import dev.exposejae.deathtracker.wcl.WarcraftLogsApiException;
import org.springframework.graphql.client.GraphQlClientException;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

/**
 * How one API request may use Warcraft Logs, and what happened when it did ("graceful degradation").
 * <p>
 * Every Warcraft Logs call goes through {@link #attempt}. The first upstream failure (typically the hourly
 * rate limit) is remembered and switches the rest of the request to stored data: no more calls are made,
 * and the response gets a {@link DataNotice} saying it may be incomplete. Only when nothing at all is stored
 * does the original error reach the user. One instance per request; safe to share across virtual threads.
 */
public final class FetchContext {

    private final boolean storedOnly;
    private final AtomicReference<RuntimeException> failure = new AtomicReference<>();
    private final AtomicInteger skippedReports = new AtomicInteger();
    private final AtomicInteger skippedRuns = new AtomicInteger();

    private FetchContext(boolean storedOnly) {
        this.storedOnly = storedOnly;
    }

    /** Normal request: call Warcraft Logs for whatever is not stored, fall back to stored data on failure. */
    public static FetchContext live() {
        return new FetchContext(false);
    }

    /** Never call Warcraft Logs: answer instantly from what is stored (the UI refreshes right after). */
    public static FetchContext storedOnly() {
        return new FetchContext(true);
    }

    /** False once a call failed (or in stored-only mode): the rest of the request uses stored data. */
    public boolean mayCallUpstream() {
        return !storedOnly && failure.get() == null;
    }

    /**
     * Runs a Warcraft Logs call. If calls are off, or this one fails in a way stored data can make up for,
     * returns {@code fallback} instead. Other exceptions (e.g. character not found) propagate.
     */
    public <T> T attempt(Supplier<T> call, T fallback) {
        if (!mayCallUpstream()) {
            return fallback;
        }
        try {
            return call.get();
        } catch (RuntimeException e) {
            if (!isUpstreamFailure(e)) {
                throw e;
            }
            failure.compareAndSet(null, e);
            return fallback;
        }
    }

    public void skippedReport() {
        skippedReports.incrementAndGet();
    }

    public void skippedRuns(int count) {
        skippedRuns.addAndGet(count);
    }

    /** The exception to throw when there is nothing stored to show: the upstream error if there was one. */
    public RuntimeException nothingStored() {
        RuntimeException cause = failure.get();
        return cause != null ? cause : new NoStoredDataException();
    }

    /** Null when everything came from (or was checked against) Warcraft Logs. */
    public DataNotice notice() {
        RuntimeException cause = failure.get();
        if (cause != null) {
            return isRateLimited(cause)
                    ? notice(DataNotice.Reason.RATE_LIMITED,
                    "Warcraft Logs rate limit reached: showing stored data, which may be incomplete or out of date.")
                    : notice(DataNotice.Reason.UPSTREAM_ERROR,
                    "Warcraft Logs could not be reached: showing stored data, which may be incomplete or out of date.");
        }
        if (storedOnly) {
            return notice(DataNotice.Reason.STORED_ONLY, "Stored data only, not checked against Warcraft Logs yet.");
        }
        return null;
    }

    private DataNotice notice(DataNotice.Reason reason, String message) {
        return new DataNotice(reason, message, skippedReports.get(), skippedRuns.get());
    }

    /** Failures of the Warcraft Logs API itself, as opposed to "your input is wrong" or bugs. */
    public static boolean isUpstreamFailure(Throwable e) {
        return e instanceof WarcraftLogsApiException
                || e instanceof GraphQlClientException
                || e instanceof RestClientException
                || e instanceof OAuth2AuthorizationException;
    }

    public static boolean isRateLimited(Throwable throwable) {
        for (Throwable current = throwable; current != null; current = current.getCause()) {
            if (current instanceof HttpClientErrorException.TooManyRequests) {
                return true;
            }
        }
        return false;
    }
}
