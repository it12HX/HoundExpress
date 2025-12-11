package com.sabueso.core.config;

import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 *   WebClient configuration:
 * - normalWebClientBuilder -> para endpoints normales (ej. http://www.google.com)
 * - loadBalancedWebClientBuilder -> para consumir microservicios mediante balanceo (ej lb://msvc-db)
 */
@Configuration
public class WebClientConfig {

    @Bean
    public WebClient.Builder normalWebClientBuilder() {
        return WebClient.builder()
                .exchangeStrategies(org.springframework.web.reactive.function.client.ExchangeStrategies.builder()
                        .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(-1))
                        .build());
    }

    @LoadBalanced
    @Bean
    public WebClient.Builder loadBalancedWebClientBuilder() {
        return WebClient.builder()
                .exchangeStrategies(org.springframework.web.reactive.function.client.ExchangeStrategies.builder()
                        .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(-1))
                        .build());
    }
}

