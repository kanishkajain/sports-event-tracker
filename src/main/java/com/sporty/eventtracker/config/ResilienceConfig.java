package com.sporty.eventtracker.config;

import com.sporty.eventtracker.service.TransientFetchException;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class ResilienceConfig {

    /**
     * Retry policy used by ScoreFetcher. Only retries on transient failures
     * (5xx, IO errors, timeouts) — explicitly NOT on 4xx, which means our
     * request is wrong and retrying won't help.
     * <p>
     * Backoff is exponential with a cap, so under sustained upstream stress
     * we don't pile on with tighter and tighter retries.
     */
    @Bean
    public Retry scoringRetry(AppProperties props) {
        AppProperties.Retry r = props.retry();
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(r.maxAttempts())
                .intervalFunction(io.github.resilience4j.core.IntervalFunction.ofExponentialBackoff(
                        Duration.ofMillis(r.initialBackoff().toMillis()),
                        r.multiplier(),
                        Duration.ofMillis(r.maxBackoff().toMillis())
                ))
                .retryExceptions(TransientFetchException.class)
                .failAfterMaxAttempts(true)
                .build();
        return Retry.of("scoring-api", config);
    }
}
