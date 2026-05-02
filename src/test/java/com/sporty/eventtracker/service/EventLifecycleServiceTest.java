package com.sporty.eventtracker.service;

import com.sporty.eventtracker.config.AppProperties;
import com.sporty.eventtracker.dto.EventStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.TaskScheduler;

import java.time.Duration;
import java.util.concurrent.ScheduledFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for EventLifecycleService — schedule/cancel idempotency.
 * No wall-clock waits; we mock the TaskScheduler and assert on calls.
 */
class EventLifecycleServiceTest {

    private TaskScheduler scheduler;
    private ScheduledFuture<?> futureMock;
    private EventLifecycleService service;

    @BeforeEach
    void setUp() {
        scheduler = mock(TaskScheduler.class);
        futureMock = mock(ScheduledFuture.class);
        when(futureMock.isCancelled()).thenReturn(false);
        when(futureMock.isDone()).thenReturn(false);
        doReturn(futureMock).when(scheduler).scheduleAtFixedRate(any(Runnable.class), any(Duration.class));

        AppProperties props = new AppProperties(
                new AppProperties.Scheduler(2, Duration.ofSeconds(10)),
                new AppProperties.ExternalApi("http://x", Duration.ofSeconds(2), Duration.ofSeconds(3)),
                new AppProperties.Retry(3, Duration.ofMillis(300), Duration.ofMillis(1500), 2.0),
                new AppProperties.Kafka("scores")
        );
        service = new EventLifecycleService(scheduler, mock(ScoreFetcher.class),
                mock(ScorePublisher.class), props);
    }

    @Test
    void liveSchedulesPolling() {
        service.handleStatusUpdate("e1", EventStatus.LIVE);

        verify(scheduler, times(1)).scheduleAtFixedRate(any(Runnable.class), eq(Duration.ofSeconds(10)));
        assertThat(service.liveEvents()).containsExactly("e1");
    }

    @Test
    void duplicateLiveIsNoOp() {
        service.handleStatusUpdate("e1", EventStatus.LIVE);
        service.handleStatusUpdate("e1", EventStatus.LIVE);
        service.handleStatusUpdate("e1", EventStatus.LIVE);

        verify(scheduler, times(1)).scheduleAtFixedRate(any(Runnable.class), any(Duration.class));
        assertThat(service.liveEvents()).containsExactly("e1");
    }

    @Test
    void notLiveCancelsPolling() {
        service.handleStatusUpdate("e1", EventStatus.LIVE);
        service.handleStatusUpdate("e1", EventStatus.NOT_LIVE);

        verify(futureMock).cancel(false);
        assertThat(service.liveEvents()).isEmpty();
    }

    @Test
    void notLiveOnUnknownEventIsNoOp() {
        service.handleStatusUpdate("never-seen", EventStatus.NOT_LIVE);

        verifyNoInteractions(scheduler);
        assertThat(service.liveEvents()).isEmpty();
    }

    @Test
    void independentEventsScheduleSeparately() {
        service.handleStatusUpdate("e1", EventStatus.LIVE);
        service.handleStatusUpdate("e2", EventStatus.LIVE);

        verify(scheduler, times(2)).scheduleAtFixedRate(any(Runnable.class), any(Duration.class));
        assertThat(service.liveEvents()).containsExactlyInAnyOrder("e1", "e2");
    }

    @Test
    void shutdownCancelsAllRunningTasks() {
        service.handleStatusUpdate("e1", EventStatus.LIVE);
        service.handleStatusUpdate("e2", EventStatus.LIVE);

        service.shutdown();

        verify(futureMock, times(2)).cancel(false);
        assertThat(service.liveEvents()).isEmpty();
    }
}
