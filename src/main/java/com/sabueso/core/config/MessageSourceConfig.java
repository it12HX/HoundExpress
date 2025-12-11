package com.sabueso.core.config;

import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.Locale;

@Configuration
public class MessageSourceConfig {

    @Bean
    @Primary  // 🔵 AGREGAR: Marcar como bean primario
    public MessageSource messageSource() {
        ReloadableResourceBundleMessageSource ms = new ReloadableResourceBundleMessageSource();

        ms.setBasenames(
                "classpath:ValidationMessages",
                "classpath:messages"
        );

        ms.setDefaultEncoding("UTF-8");
        ms.setDefaultLocale(Locale.ENGLISH);
        ms.setUseCodeAsDefaultMessage(true);

        // 🔵 AGREGAR: Esta es la línea más importante
        ms.setFallbackToSystemLocale(false);

        // 🔵 AGREGAR: Mejor control de caché
        ms.setCacheSeconds(3600);

        return ms;
    }

    @Bean
    @Primary  // 🔵 AGREGAR NUEVO BEAN: Para forzar validaciones en inglés
    public LocalValidatorFactoryBean validator() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.setValidationMessageSource(messageSource());
        return validator;
    }
}