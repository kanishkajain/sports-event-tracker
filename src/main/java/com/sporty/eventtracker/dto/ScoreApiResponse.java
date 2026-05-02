package com.sporty.eventtracker.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Mirrors the external scoring API contract:
 * <pre>{ "eventId": "1234", "currentScore": "0:0" }</pre>
 * Unknown fields are ignored so the upstream can add new ones without breaking us.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ScoreApiResponse(String eventId, String currentScore) {
}
