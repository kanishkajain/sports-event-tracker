package com.sporty.eventtracker.service;

/**
 * Marker exception for failures that are worth retrying — 5xx, IO errors, timeouts.
 * Anything else (e.g. 4xx) is wrapped in a plain RuntimeException so the retry
 * policy ignores it.
 */
public class TransientFetchException extends RuntimeException {
    public TransientFetchException(String message, Throwable cause) {
        super(message, cause);
    }
}
