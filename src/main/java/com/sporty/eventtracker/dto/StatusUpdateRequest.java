package com.sporty.eventtracker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Payload for POST /events/status. eventId is treated as a free-form string
 * (numeric ids serialize cleanly that way too).
 * {@code @Size(max=128)} bounds the id length so junk input can't bloat the
 * in-memory map keys or the Kafka partition key.
 */
public record StatusUpdateRequest(
        @NotBlank
        @Size(max = 128, message = "eventId must be at most 128 characters")
        String eventId,
        @NotNull EventStatus status
) {
}
