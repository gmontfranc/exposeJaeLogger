package dev.exposejae.deathtracker.wcl;

public class WarcraftLogsApiException extends RuntimeException {

    public WarcraftLogsApiException(String message) {
        super(message);
    }

    public WarcraftLogsApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
