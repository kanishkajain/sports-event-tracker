package com.sporty.eventtracker.service;

import com.sporty.eventtracker.config.AppProperties;
import com.sporty.eventtracker.dto.ScoreApiResponse;
import io.github.resilience4j.retry.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Calls the external scoring API for a given eventId, with retries on
 * transient failures only. The retry policy is owned by ResilienceConfig;
 * this class wires it up around the actual HTTP call.
 */
@Component
public class ScoreFetcher {

    private static final Logger log = LoggerFactory.getLogger(ScoreFetcher.class);

    private final RestClient restClient;
    private final Retry retry;
    private final String urlTemplate;

    public ScoreFetcher(RestClient scoringRestClient,
                        Retry scoringRetry,
                        AppProperties props) {
        this.restClient = scoringRestClient;
        this.retry = scoringRetry;
        this.urlTemplate = props.externalApi().url();
    }

    public ScoreApiResponse fetch(String eventId) {
        return Retry.decorateSupplier(retry, () -> fetchOnce(eventId)).get();
    }

    private ScoreApiResponse fetchOnce(String eventId) {
        try {
            ScoreApiResponse response = restClient.get()
                    .uri(urlTemplate, eventId)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        // Don't wrap as transient — 4xx means the request is bad, retrying won't help.
                        throw new IllegalStateException(
                                "Non-retryable client error from scoring API: " + res.getStatusCode());
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (req, res) -> {
                        throw new TransientFetchException(
                                "Server error from scoring API: " + res.getStatusCode(), null);
                    })
                    .body(ScoreApiResponse.class);

            if (response == null) {
                throw new TransientFetchException("Empty body from scoring API", null);
            }
            return response;
        } catch (ResourceAccessException e) {
            // I/O error — connection refused, read timeout, socket reset. Worth retrying.
            throw new TransientFetchException("Transport error calling scoring API", e);
        } catch (TransientFetchException | IllegalStateException e) {
            throw e;
        } catch (RuntimeException e) {
            // Unknown failure — assume transient rather than swallowing silently.
            throw new TransientFetchException("Unexpected error calling scoring API", e);
        }
    }
}
