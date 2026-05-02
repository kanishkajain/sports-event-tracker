package com.sporty.eventtracker.service;

import com.sporty.eventtracker.config.AppProperties;
import com.sporty.eventtracker.domain.ScoreUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

/**
 * Publishes ScoreUpdate messages to Kafka.
 * <p>
 * Uses the eventId as the partition key so all updates for one event land
 * on the same partition and are observed in order by consumers.
 * <p>
 * Idempotency is configured at the producer level (enable.idempotence=true,
 * acks=all) — see application.yml. That guarantees that producer-side
 * retries on transient broker errors won't cause duplicates.
 */
@Component
public class ScorePublisher {

    private static final Logger log = LoggerFactory.getLogger(ScorePublisher.class);

    private final KafkaTemplate<String, ScoreUpdate> kafkaTemplate;
    private final String topic;

    public ScorePublisher(KafkaTemplate<String, ScoreUpdate> kafkaTemplate, AppProperties props) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = props.kafka().topic();
    }

    /**
     * Publishes asynchronously. The returned future completes when the broker
     * acks (or fails). We never block on it — the polling task is fire-and-log.
     * Retry is managed by spring properties defined in application.yml
     */
    public CompletableFuture<Void> publish(ScoreUpdate message) {
        return kafkaTemplate.send(topic, message.eventId(), message)
                .handle((result, ex) -> {
                    if (ex != null) {
                        log.atError()
                                .setMessage("Publish failed for event={} messageId={}")
                                .addArgument(message.eventId())
                                .addArgument(message.messageId())
                                .addKeyValue("eventId", message.eventId())
                                .addKeyValue("messageId", message.messageId())
                                .setCause(ex)
                                .log();
                    } else {
                        var md = result.getRecordMetadata();
                        log.atDebug()
                                .setMessage("Published event={} messageId={} -> {}-{}@{}")
                                .addArgument(message.eventId())
                                .addArgument(message.messageId())
                                .addArgument(md.topic())
                                .addArgument(md.partition())
                                .addArgument(md.offset())
                                .addKeyValue("eventId", message.eventId())
                                .addKeyValue("messageId", message.messageId())
                                .addKeyValue("topic", md.topic())
                                .addKeyValue("partition", md.partition())
                                .addKeyValue("offset", md.offset())
                                .log();
                    }
                    return null;
                });
    }
}
