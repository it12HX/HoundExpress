package com.sabueso.core.config;

import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.server.i18n.AcceptHeaderLocaleContextResolver;
import org.springframework.web.server.i18n.LocaleContextResolver;

import java.util.Locale;

@Configuration
public class LocaleConfig {

    @PostConstruct
    public void init() {
        // 🔵 AGREGAR: Forzar inglés a nivel de JVM
        Locale.setDefault(Locale.ENGLISH);
        System.setProperty("user.language", "en");
        System.setProperty("user.country", "US");
    }

    @Bean
    public LocaleContextResolver localeResolver() {
        AcceptHeaderLocaleContextResolver resolver = new AcceptHeaderLocaleContextResolver();
        resolver.setDefaultLocale(Locale.ENGLISH);
        return resolver;
    }
}