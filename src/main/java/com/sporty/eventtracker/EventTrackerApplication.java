package com.sporty.eventtracker;

import com.sporty.eventtracker.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class EventTrackerApplication {

    public static void main(String[] args) {
        SpringApplication.run(EventTrackerApplication.class, args);
    }
}
