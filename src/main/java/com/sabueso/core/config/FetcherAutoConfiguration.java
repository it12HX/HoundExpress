package com.sabueso.core.config;

import com.sabueso.core.fetcher.Fetcher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;



@Configuration
public class FetcherAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public Fetcher fetcher(
            @Qualifier("normalWebClientBuilder") WebClient.Builder normalBuilder,
            @Qualifier("loadBalancedWebClientBuilder") WebClient.Builder lbBuilder,
            ObjectMapper mapper
    ) {
        return new Fetcher(normalBuilder, lbBuilder, mapper);
    }
}

