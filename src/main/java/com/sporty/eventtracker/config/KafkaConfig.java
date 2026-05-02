package com.sporty.eventtracker.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Auto-creates the topic on app startup so the demo "just works" against a
 * fresh Kafka. Spring Boot's KafkaAutoConfiguration picks up the {@link NewTopic}
 * bean and uses an admin client to create it.
 * <p>
 * The producer (idempotence, acks=all, etc.) is wired entirely from
 * spring.kafka.producer.* in application.yml — KafkaTemplate is provided
 * by Boot's autoconfiguration.
 */
@Configuration
public class KafkaConfig {

    @Bean
    public NewTopic scoresTopic(AppProperties props) {
        return TopicBuilder.name(props.kafka().topic())
                .partitions(10)
                .replicas(1)
                .build();
    }
}
