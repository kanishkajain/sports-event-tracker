package com.sporty.eventtracker.service;

import com.sporty.eventtracker.config.AppProperties;
import com.sporty.eventtracker.dto.ScoreApiResponse;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Tests the retry / no-retry behavior of ScoreFetcher.
 * Uses MockRestServiceServer to drive the underlying HTTP client.
 */
class ScoreFetcherTest {

    private MockRestServiceServer mockServer;
    private ScoreFetcher fetcher;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient client = builder.build();

        AppProperties props = new AppProperties(
                new AppProperties.Scheduler(2, Duration.ofSeconds(10)),
                new AppProperties.ExternalApi("http://api/score?eventId={eventId}",
                        Duration.ofSeconds(2), Duration.ofSeconds(3)),
                new AppProperties.Retry(3, Duration.ofMillis(10), Duration.ofMillis(20), 2.0),
                new AppProperties.Kafka("scores")
        );

        Retry retry = Retry.of("test", RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(10))
                .retryExceptions(TransientFetchException.class)
                .build());

        fetcher = new ScoreFetcher(client, retry, props);
    }

    @Test
    void happyPath_returnsResponse() {
        mockServer.expect(requestTo("http://api/score?eventId=evt-1"))
                .andRespond(withSuccess(
                        "{\"eventId\":\"evt-1\",\"currentScore\":\"3:2\"}",
                        MediaType.APPLICATION_JSON));

        ScoreApiResponse r = fetcher.fetch("evt-1");

        assertThat(r.eventId()).isEqualTo("evt-1");
        assertThat(r.currentScore()).isEqualTo("3:2");
        mockServer.verify();
    }

    @Test
    void serverError_retriesUpToMaxAttempts_thenThrows() {
        mockServer.expect(requestTo("http://api/score?eventId=evt-1")).andRespond(withServerError());
        mockServer.expect(requestTo("http://api/score?eventId=evt-1")).andRespond(withServerError());
        mockServer.expect(requestTo("http://api/score?eventId=evt-1")).andRespond(withServerError());

        assertThatThrownBy(() -> fetcher.fetch("evt-1"))
                .isInstanceOf(TransientFetchException.class);

        mockServer.verify();
    }

    @Test
    void serverError_thenSuccess_recovers() {
        mockServer.expect(requestTo("http://api/score?eventId=evt-1")).andRespond(withServerError());
        mockServer.expect(requestTo("http://api/score?eventId=evt-1"))
                .andRespond(withSuccess(
                        "{\"eventId\":\"evt-1\",\"currentScore\":\"0:0\"}",
                        MediaType.APPLICATION_JSON));

        ScoreApiResponse r = fetcher.fetch("evt-1");

        assertThat(r.currentScore()).isEqualTo("0:0");
        mockServer.verify();
    }

    @Test
    void clientError_doesNotRetry() {
        mockServer.expect(requestTo("http://api/score?eventId=evt-1"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> fetcher.fetch("evt-1"))
                .isInstanceOf(IllegalStateException.class);

        mockServer.verify();
    }
}
