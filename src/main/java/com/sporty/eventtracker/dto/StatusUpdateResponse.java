package com.sporty.eventtracker.dto;

/**
 * Response body returned by POST /api/events/status. Echoes back the eventId
 * and status the caller submitted, plus a human-readable message describing
 * what happened.
 */
public record StatusUpdateResponse(
        String eventId,
        EventStatus status,
        String message
) {
    public static StatusUpdateResponse of(String eventId, EventStatus status) {
        String msg = (status == EventStatus.LIVE) ? "Event is live" : "Event is not live";
        return new StatusUpdateResponse(eventId, status, msg);
    }
}
