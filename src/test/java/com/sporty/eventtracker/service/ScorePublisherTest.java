package com.sporty.eventtracker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sporty.eventtracker.domain.ScoreUpdate;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.EmbeddedKafkaKraftBroker;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.apache.kafka.clients.producer.ProducerConfig.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spins up an embedded Kafka broker and verifies that ScorePublisher
 * actually serializes a message and lands it on the configured topic
 * with eventId as the key.
 */
class ScorePublisherTest {

    private static final String TOPIC = "test.scores";
    private static EmbeddedKafkaBroker broker;
    private static KafkaTemplate<String, ScoreUpdate> template;

    @BeforeAll
    static void startBroker() {
        // KRaft-mode embedded broker — no Zookeeper needed.
        broker = new EmbeddedKafkaKraftBroker(1, 1, TOPIC);
        broker.afterPropertiesSet();

        Map<String, Object> producerProps = new HashMap<>();
        producerProps.put(BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString());
        producerProps.put(KEY_SERIALIZER_CLASS_CONFIG, org.apache.kafka.common.serialization.StringSerializer.class);
        producerProps.put(VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);
        producerProps.put(ACKS_CONFIG, "all");
        producerProps.put(ENABLE_IDEMPOTENCE_CONFIG, true);

        template = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(producerProps));
    }

    @AfterAll
    static void stopBroker() {
        if (template != null) template.destroy();
        if (broker != null) broker.destroy();
    }

    @Test
    void publishesMessageWithEventIdKey() throws Exception {
        com.sporty.eventtracker.config.AppProperties props = new com.sporty.eventtracker.config.AppProperties(
                new com.sporty.eventtracker.config.AppProperties.Scheduler(2, Duration.ofSeconds(10)),
                new com.sporty.eventtracker.config.AppProperties.ExternalApi("http://x", Duration.ofSeconds(2), Duration.ofSeconds(3)),
                new com.sporty.eventtracker.config.AppProperties.Retry(3, Duration.ofMillis(300), Duration.ofMillis(1500), 2.0),
                new com.sporty.eventtracker.config.AppProperties.Kafka(TOPIC)
        );
        ScorePublisher publisher = new ScorePublisher(template, props);

        // Consumer to read what we publish.
        Map<String, Object> consumerProps = KafkaTestUtils.consumerProps("test-group", "true", broker);
        Consumer<String, String> consumer = new org.apache.kafka.clients.consumer.KafkaConsumer<>(
                consumerProps,
                new org.apache.kafka.common.serialization.StringDeserializer(),
                new org.apache.kafka.common.serialization.StringDeserializer());
        consumer.subscribe(Collections.singletonList(TOPIC));

        ScoreUpdate msg = new ScoreUpdate(UUID.randomUUID().toString(), "evt-42", "1:1", Instant.now());

        publisher.publish(msg).get();

        ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(5));
        assertThat(records.count()).isEqualTo(1);
        ConsumerRecord<String, String> rec = records.iterator().next();
        assertThat(rec.key()).isEqualTo("evt-42");

        ObjectMapper json = new ObjectMapper();
        Map<String, Object> body = json.readValue(rec.value(), Map.class);
        assertThat(body).containsEntry("eventId", "evt-42").containsEntry("currentScore", "1:1");
        assertThat(body.get("messageId")).isNotNull();

        consumer.close();
    }
}
