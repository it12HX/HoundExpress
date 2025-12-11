package com.sabueso.core.config;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * Auto-configuración central para registrar automáticamente todos los
 * componentes de la librería sabueso-core-lib al ser importada en un microservicio.
 */
@Configuration
@ComponentScan(basePackages = {
        "com.sabueso.core.audit",
        "com.sabueso.core.interceptor",
        "com.sabueso.core.exception",
        "com.sabueso.core.util"
})
public class CoreAutoConfiguration {
}
