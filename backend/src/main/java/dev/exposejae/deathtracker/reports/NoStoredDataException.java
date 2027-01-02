package dev.exposejae.deathtracker.reports;

/** A stored-only request (or a failed Warcraft Logs call) found nothing stored for this character. */
public class NoStoredDataException extends RuntimeException {

    public NoStoredDataException() {
        super("Nothing stored yet for this character.");
    }
}
