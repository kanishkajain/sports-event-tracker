package com.sporty.eventtracker.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Strongly-typed config bound from the "app.*" prefix in application.yml.
 * Using a record keeps it immutable and removes boilerplate.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Scheduler scheduler,
        ExternalApi externalApi,
        Retry retry,
        Kafka kafka
) {

    public record Scheduler(int poolSize, Duration pollInterval) {
    }

    public record ExternalApi(String url, Duration connectTimeout, Duration readTimeout) {
    }

    public record Retry(int maxAttempts, Duration initialBackoff, Duration maxBackoff, double multiplier) {
    }

    public record Kafka(String topic) {
    }
}
