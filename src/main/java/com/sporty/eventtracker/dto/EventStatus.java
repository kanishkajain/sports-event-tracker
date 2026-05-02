package com.sporty.eventtracker.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * Status of an event from the perspective of the status update endpoint.
 * <p>
 * Accepts exactly two string values in JSON, matched case-sensitively:
 * <pre>
 *   { "status": "live" }
 *   { "status": "not live" }
 * </pre>
 * Anything else — boolean values, alternate casings, alternate spellings
 * like {@code "NOT_LIVE"} — is rejected at deserialization with an
 * {@code IllegalArgumentException}, which the {@code GlobalExceptionHandler}
 * surfaces as a 400 with the {@code ApiError} envelope.
 * <p>
 * The spec originally permitted {@code boolean} too, but we deliberately
 * narrowed the contract to the two canonical strings to keep the API
 * surface small and unambiguous.
 */
public enum EventStatus {
    LIVE,
    NOT_LIVE;

    @JsonCreator
    public static EventStatus fromJson(String value) {
        if (value == null) {
            return null;
        }
        return switch (value) {
            case "live" -> LIVE;
            case "not live" -> NOT_LIVE;
            default -> throw new IllegalArgumentException(
                    "Unknown event status: '" + value + "'. Must be 'live' or 'not live'");
        };
    }
}
