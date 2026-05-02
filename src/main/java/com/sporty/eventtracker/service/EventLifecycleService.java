package com.sporty.eventtracker.service;

import com.sporty.eventtracker.config.AppProperties;
import com.sporty.eventtracker.dto.EventStatus;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * Owns the in-memory map of live events to their scheduled polling futures.
 * <p>
 * <strong>Idempotency:</strong> repeating the same status is a no-op. Submitting
 * LIVE for an already-live event does not double-schedule; submitting NOT_LIVE
 * for an already-stopped event is silently fine.
 * <p>
 */
@Service
public class EventLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(EventLifecycleService.class);

    private final ConcurrentHashMap<String, ScheduledFuture<?>> activeEvents = new ConcurrentHashMap<>();
    private final TaskScheduler taskScheduler;
    private final ScoreFetcher fetcher;
    private final ScorePublisher publisher;
    private final Duration pollInterval;

    public EventLifecycleService(TaskScheduler taskScheduler,
                                 ScoreFetcher fetcher,
                                 ScorePublisher publisher,
                                 AppProperties props) {
        this.taskScheduler = taskScheduler;
        this.fetcher = fetcher;
        this.publisher = publisher;
        this.pollInterval = props.scheduler().pollInterval();
    }

    public void handleStatusUpdate(String eventId, EventStatus status) {
        if (status == EventStatus.LIVE) {
            activate(eventId);
        } else {
            deactivate(eventId);
        }
    }

    private void activate(String eventId) {
        activeEvents.compute(eventId, (id, existing) -> {
            if (isLive(existing)) {
                log.atInfo()
                        .setMessage("Event {} already live; status update is a no-op")
                        .addArgument(id)
                        .addKeyValue("eventId", id)
                        .addKeyValue("action", "activate-noop")
                        .log();
                return existing;
            }
            log.atInfo()
                    .setMessage("Activating polling for event {} (every {})")
                    .addArgument(id)
                    .addArgument(pollInterval)
                    .addKeyValue("eventId", id)
                    .addKeyValue("action", "activate")
                    .addKeyValue("pollInterval", pollInterval.toString())
                    .log();
            ScorePollingTask task = new ScorePollingTask(id, fetcher, publisher);
            // scheduleAtFixedRate honors a strict 10s wall-clock cadence.
            // Pile-up risk under slow upstream is handled by the ScorePollingTask
            return taskScheduler.scheduleAtFixedRate(task, pollInterval);
        });
    }

    private void deactivate(String eventId) {
        activeEvents.compute(eventId, (id, existing) -> {
            if (existing == null) {
                log.atInfo()
                        .setMessage("Event {} not live; status update is a no-op")
                        .addArgument(id)
                        .addKeyValue("eventId", id)
                        .addKeyValue("action", "deactivate-noop")
                        .log();
                return null;
            }
            log.atInfo()
                    .setMessage("Deactivating polling for event {}")
                    .addArgument(id)
                    .addKeyValue("eventId", id)
                    .addKeyValue("action", "deactivate")
                    .log();
            // cancel(false): don't interrupt a running tick mid-flight; let it
            // finish cleanly. At most one trailing publish may occur, which
            // is acceptable for a score feed.
            existing.cancel(false);
            return null;
        });
    }

    /** Snapshot of currently live event ids — useful for tests and ops. */
    public Set<String> liveEvents() {
        return Set.copyOf(activeEvents.keySet());
    }

    private static boolean isLive(ScheduledFuture<?> f) {
        return f != null && !f.isCancelled() && !f.isDone();
    }

    @PreDestroy
    public void shutdown() {
        int activeCount = activeEvents.size();
        log.atInfo()
                .setMessage("Shutting down lifecycle service; cancelling {} active polling tasks")
                .addArgument(activeCount)
                .addKeyValue("activeCount", activeCount)
                .addKeyValue("action", "shutdown")
                .log();
        for (Map.Entry<String, ScheduledFuture<?>> e : activeEvents.entrySet()) {
            try {
                e.getValue().cancel(false);
            } catch (Exception ex) {
                log.atError()
                        .setMessage("Error cancelling task for event {}")
                        .addArgument(e.getKey())
                        .addKeyValue("eventId", e.getKey())
                        .setCause(ex)
                        .log();
            }
        }
        activeEvents.clear();
    }
}
