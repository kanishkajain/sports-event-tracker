package com.sporty.eventtracker.service;

import com.sporty.eventtracker.domain.ScoreUpdate;
import com.sporty.eventtracker.dto.ScoreApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The unit of work scheduled every 10 seconds for one live event.
 * Cadence is "every 10s, skip if busy": if the previous tick is still
 * running when the scheduler fires the next one, the new tick exits
 * immediately rather than queueing. This bounds thread usage at 1
 * concurrent tick per event regardless of upstream behavior.
 */
public class ScorePollingTask implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(ScorePollingTask.class);

    private final String eventId;
    private final ScoreFetcher fetcher;
    private final ScorePublisher publisher;
    private final AtomicBoolean inFlight = new AtomicBoolean(false);

    public ScorePollingTask(String eventId,
                            ScoreFetcher fetcher,
                            ScorePublisher publisher) {
        this.eventId = eventId;
        this.fetcher = fetcher;
        this.publisher = publisher;
    }

    @Override
    public void run() {
        if (!inFlight.compareAndSet(false, true)) {
            log.atWarn()
                    .setMessage("Tick skipped for event={}: previous tick still in flight")
                    .addArgument(eventId)
                    .addKeyValue("eventId", eventId)
                    .addKeyValue("reason", "overlap")
                    .log();
            return;
        }
        try {
            doTick();
        } finally {
            inFlight.set(false);
        }
    }

    private void doTick() {
        long started = System.nanoTime();
        try {
            log.atDebug()
                    .setMessage("Tick start for event={}")
                    .addArgument(eventId)
                    .addKeyValue("eventId", eventId)
                    .log();
            ScoreApiResponse api = fetcher.fetch(eventId);
            ScoreUpdate message = new ScoreUpdate(
                    UUID.randomUUID().toString(),
                    eventId,
                    api.currentScore(),
                    Instant.now()
            );
            publisher.publish(message);
            long elapsedMs = (System.nanoTime() - started) / 1_000_000;
            log.atInfo()
                    .setMessage("Tick complete for event={}: score={} elapsed_ms={}")
                    .addArgument(eventId)
                    .addArgument(api.currentScore())
                    .addArgument(elapsedMs)
                    .addKeyValue("eventId", eventId)
                    .addKeyValue("score", api.currentScore())
                    .addKeyValue("elapsedMs", elapsedMs)
                    .log();
        } catch (Exception e) {
            // After-retries exhaustion (or non-retryable). Log + swallow,
            // and let the next scheduled tick try again.
            log.atError()
                    .setMessage("Tick failed for event={}")
                    .addArgument(eventId)
                    .addKeyValue("eventId", eventId)
                    .setCause(e)
                    .log();
        }
    }

    /** For tests. */
    boolean isInFlight() {
        return inFlight.get();
    }
}
