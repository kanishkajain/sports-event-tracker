package com.sporty.eventtracker.service;

import com.sporty.eventtracker.domain.ScoreUpdate;
import com.sporty.eventtracker.dto.ScoreApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ScorePollingTaskTest {

    private ScoreFetcher fetcher;
    private ScorePublisher publisher;
    private ScorePollingTask task;

    @BeforeEach
    void setUp() {
        fetcher = mock(ScoreFetcher.class);
        publisher = mock(ScorePublisher.class);
        when(publisher.publish(any())).thenReturn(CompletableFuture.completedFuture(null));
        task = new ScorePollingTask("evt-1", fetcher, publisher);
    }

    @Test
    void happyPath_fetchesAndPublishes() {
        when(fetcher.fetch("evt-1")).thenReturn(new ScoreApiResponse("evt-1", "1:2"));

        task.run();

        ArgumentCaptor<ScoreUpdate> captor = ArgumentCaptor.forClass(ScoreUpdate.class);
        verify(publisher).publish(captor.capture());
        ScoreUpdate published = captor.getValue();
        assertThat(published.eventId()).isEqualTo("evt-1");
        assertThat(published.currentScore()).isEqualTo("1:2");
        assertThat(published.messageId()).isNotBlank();
        assertThat(published.fetchedAt()).isNotNull();
    }

    @Test
    void fetcherThrows_skipsPublish() {
        when(fetcher.fetch("evt-1"))
                .thenThrow(new TransientFetchException("retry exhausted", new RuntimeException()));

        task.run();

        verifyNoInteractions(publisher);
    }

    @Test
    void overlappingTick_isSkippedNotQueued() throws Exception {
        // Block the first tick inside fetch() so we can fire the second one
        // while the first is still in-flight.
        CountDownLatch fetchEntered = new CountDownLatch(1);
        CountDownLatch releaseFetch = new CountDownLatch(1);
        when(fetcher.fetch("evt-1")).thenAnswer(inv -> {
            fetchEntered.countDown();
            releaseFetch.await(2, TimeUnit.SECONDS);
            return new ScoreApiResponse("evt-1", "0:0");
        });

        Thread first = new Thread(task);
        first.start();
        assertThat(fetchEntered.await(2, TimeUnit.SECONDS)).isTrue();

        // Second invocation while first is still in flight: must short-circuit.
        task.run();
        // Only the first call should have reached the fetcher.
        verify(fetcher, times(1)).fetch("evt-1");

        releaseFetch.countDown();
        first.join(2000);

        // After first completes, in-flight flag is reset and a fresh run goes through.
        task.run();
        verify(fetcher, times(2)).fetch("evt-1");
    }
}
