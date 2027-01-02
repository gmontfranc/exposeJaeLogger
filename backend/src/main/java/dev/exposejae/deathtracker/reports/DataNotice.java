package dev.exposejae.deathtracker.reports;

/**
 * Attached to a response that was (partly) built from stored data instead of fresh Warcraft Logs data.
 *
 * @param skippedReports reports we know exist but never downloaded, so they are missing from the response
 * @param skippedRuns    runs whose deaths were never downloaded, so they are missing from the response
 */
public record DataNotice(Reason reason, String message, int skippedReports, int skippedRuns) {

    public enum Reason {
        /** Warcraft Logs answered "too many requests": the hourly point budget is spent. */
        RATE_LIMITED,
        /** Warcraft Logs failed in another way (down, timeout, bad credentials...). */
        UPSTREAM_ERROR,
        /** The client asked for stored data only ({@code storedOnly=true}); Warcraft Logs was not called. */
        STORED_ONLY
    }
}
