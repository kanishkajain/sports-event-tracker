package com.sporty.eventtracker.config;

import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class HttpClientConfig {

    /**
     * RestClient with explicit connect / read timeouts pulled from config.
     * Bounding both is critical: without read timeout, a stuck upstream
     * pins the polling thread indefinitely and prevents the scheduler
     * from honoring the 10-second cadence.
     */
    @Bean
    public RestClient scoringRestClient(AppProperties props) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.DEFAULTS
                .withConnectTimeout(props.externalApi().connectTimeout())
                .withReadTimeout(props.externalApi().readTimeout());
        return RestClient.builder()
                .requestFactory(ClientHttpRequestFactories.get(settings))
                .build();
    }
}
