package com.sporty.eventtracker.domain;

import java.time.Instant;

/**
 * The message published to Kafka.
 * <p>
 * Includes a {@code messageId} (UUID) so consumers can dedup if they ever need to,
 * and a {@code fetchedAt} timestamp so consumers can reason about freshness
 * independent of broker ingest time.
 */
public record ScoreUpdate(
        String messageId,
        String eventId,
        String currentScore,
        Instant fetchedAt
) {
}
