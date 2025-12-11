# 📘Sabueso-core-lib

Librería base para los microservicios del ecosistema Sabueso.
Provee una estructura de respuesta uniforme, manejo centralizado de excepciones, trazabilidad (traceId), 
auditoría de peticiones y soporte para validaciones (@Valid) totalmente reactivo (WebFlux + R2DBC).

************************************************************************************************************************
## 🧩 Características principales

✅ Respuestas uniformes
Todos los controladores devuelven un BaseObjectDTO<T> con la misma estructura.

✅ Trazabilidad automática (traceId)
Cada request recibe un identificador único (X-Trace-Id) para rastrear su recorrido completo.

✅ Auditoría reactiva (R2DBC)
Cada petición y respuesta se registran automáticamente en la tabla audit_log.

✅ Manejo global de errores
Respuestas estandarizadas para errores de validación, JSON malformado o excepciones internas.

✅ Validaciones Jakarta
Compatible con @Valid, @NotBlank, @Email, @Min, etc., con respuestas claras y auditadas.

✅ Integración automática (AutoConfiguration)
Al importar esta librería, los filtros, handlers y servicios se registran sin necesidad de @ComponentScan.

************************************************************************************************************************

## 🧱 Estructura del proyecto  
sabueso-core-lib/  
│  
├── pom.xml  
├── README.md  
│  
├── src/main/java/  
│   └── com/sabueso/core/  
│       ├── AudioService.java  
│       ├── AudioServiceImpl.java  
│       │  
│       ├── config/  
│       │   ├── CoreAutoConfiguration.java  
│       │   ├── FetcherAutoConfiguration.java  
│       │   ├── LocaleConfig.java  
│       │   ├── MessageSourceConfig.java  
│       │   ├── WebClientConfig.java  
│       │   └── dto/  
│       │       ├── AuditLogDTO.java  
│       │       └── BaseObjectDTO.java  
│       │  
│       ├── exception/  
│       │   ├── CustomException.java  
│       │   └── CustomExceptionHandler.java  
│       │  
│       ├── fetcher/  
│       │   ├── Fetcher.java  
│       │   └── SimpleTtlCache.java  
│       │  
│       └── util/  
│           ├── HttpRequestUtils.java  
│           ├── Mapper.java  
│           └── ResponseBuilder.java  
│  
├── src/main/resources/  
│   ├── META-INF/  
│   │   └── spring/  
│   │       └── org.springframework.boot.autoconfigure.AutoConfiguration.imports  
│   │  
│   ├── Resource Bundle 'ValidationMessages'/  
│   │   ├── messages.properties  
│   │   └── ValidationMessages.properties  
│  
└── target/

************************************************************************************************************************

## ⚙️ Configuración automática

Archivo META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports:

com.sabueso.core.config.CoreAutoConfiguration
com.sabueso.core.config.WebClientConfig
com.sabueso.core.config.FetcherAutoConfiguration


Clase CoreAutoConfiguration.java:

@Configuration
@ComponentScan(basePackages = {
"com.sabueso.core.audit",
"com.sabueso.core.interceptor",
"com.sabueso.core.exception",
"com.sabueso.core.util"
})
public class CoreAutoConfiguration {
}


Esto permite que todos los componentes se autoregistren automáticamente
al importar la dependencia — sin necesidad de @ComponentScan.

************************************************************************************************************************

## 🛠️ Herramientas disponibles

- ResponseBuilder  
Retorna la respuesta estándar del sistema [BaseObjectDTO].


- Fetcher  
Servicio para obtener datos externos o de base de datos.


- AuditService  
Registra logs de auditoría automáticamente.


- Mapper  
Serialización/deserialización de entidades

************************************************************************************************************************

## 🧾 Ejemplo de respuesta estándar

```json
            {
            "traceId": "e4b02d1b-8eaf-4f01-9af6-6d9f93ed8c5d",
            "code": "SUCCESS",
            "message": "Operación exitosa",
            "date": "2025-10-24T18:15:22.048",
            "status": 200,
            "data": {
                    "id": 123,
                    "cliente": "Hound Express",
                    "peso": 2.5
                }
            }
```


************************************************************************************************************************

## 🧠 Cómo integrarlo en un microservicio

### 1️⃣ Agregar la dependencia

En el pom.xml del microservicio:

```xml

            <dependency>
                <groupId>com.sabueso</groupId>
                <artifactId>sabueso-core-lib</artifactId>
                <version>1.0.0</version>
            </dependency>
            
            <!-- Activar validaciones automáticas -->
            <dependency>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-starter-validation</artifactId>
            </dependency>
```


### 2️⃣ Instalar localmente la librería

- Mediante tu consola/bash colocarte en la raíz de la librería (microservices-sabueso\sabueso-core-lib).
- Correr el comando:
```terminalinput
            mvn clean install 
```
            Nota: Verificar que no existan mensajes de error.
- Una vez terminado el proceso ir a IntelliJ Idea
  - Mediante el menú principal (barra superior), hacer click en Build->Rebuild Project
  - Abrir el menú maven (ubicado del lado derecho del IDE con el símbolo "m").
  - Dar click en la opción: 🔃 "Sync/Reload All Maven projects"->Reload.
  - Dar click en la opción: 🔃 "Sync/Reload All Maven projects"->Sync.
    - Dar click en la opción: 📁🔃 "Generate Sources And Update Folders For All Projects"
    
            Nota: En todos los pasos esperar que termine el proceso (este puede verse como una barra 
                  color azul en la parte inferior derecha del IDE).


### 3️⃣ Configurar lenguaje de respuesta del microservicio en inglés [MicroserviceNombreApplication.java]

```java

            import java.util.Locale;//<-Importar

            @EnableDiscoveryClient
            @SpringBootApplication
            public class MicroserviceNombreApplication {
                public static void main(String[] args) {
                    Locale.setDefault(java.util.Locale.ENGLISH);//<-Así  
                    SpringApplication.run(MicroserviceNombreApplication.class, args);
                }
            
            }
```

### 4️⃣ Usar ResponseBuilder y AuditService en tus controladores

- En tu controller

```java
            import com.sabueso.core.audit.AuditService;
            import com.sabueso.core.dto.BaseObjectDTO;
            import com.sabueso.core.util.ResponseBuilder;

            @RestController
            @RequestMapping("/custom")
            @RequiredArgsConstructor
            public class CustomController {
            
                private final AuditService auditService;//<- Intancia para utilizar la auditoría
            
                @PostMapping("/endpoint")
                public Mono<ResponseEntity<BaseObjectDTO<MyDtoResponse>>> test(@Valid @RequestBody MyDtoRequest requetsDto, ServerHttpRequest request) {//<-MyDtoRequest y MyDtoResponse, son DTOs que generas en tu microservicio
                    return MyService.doSomething(args)
                            .flatMap(
                                myResponseObject->{//<- myResponseObject debe ser de tipo MyDtoResponse, si no es asi, generarlo
                                    return ResponseBuilder.create(request, requetsDto, myResponseOBject, "200", "My custom message.")//<-Genera el BaseObjectDTO
                                            .flatMap(boDto -> auditService.saveAudit(boDto));//<- Audita la respuesta y guarda en la base
                                }
                            ).onErrorResume(e ->{
                                
                                String errorMessage = "";
                                /*
                                        Tratamiento del error
                                 */
                                System.err.println(errorMessage);
                                
                                // MyDtoResponse myResponseObject = ......          <-Llena solo los campos de error de tu dto
                                return ResponseBuilder.create(request, requetsDto, myResponseObject, "500", errorMessage) 
                                        .flatMap(boDto -> auditService.saveAudit(boDto));
                            });
                            
                }
            }
```

- Ejemplo de tu DTO de parseo de body
```java
            import jakarta.validation.constraints.*;
            import lombok.Data;
            
            @Data
            public class MyDtoRequest {
                @NotNull(message="My custom message for this property.")
                private Integer id;
                @NotNull
                private String code;
                @NotBlank
                private String value;
                @Email(message = "Invalid email")
                private String email;

                @Min(value = 5, message = "Quantity must be higher than 5")
                private Integer quantity;
                /*
                            Más propiedades
                 */
                
            }
```

    Nota: Al usar anotaciones en tu DTO de parseo de body y @Valid en tu controller, se generan excepciones que son capturadas y tratadas por la librería automáticamente

- Ejemplo de tu DTO de respuesta
```java
            import lombok.Data;
            
            @Data
            public class MyDtoResponse {
                private Integer id;
                private User user;
                private Guide guide;
                private String errors;
                /*
                            Más propiedades
                 */
                
            }
```


************************************************************************************************************************

## 🧾 Tabla audit_log

Para su creación:

```sql
            CREATE TABLE `audit_log` (
                  `id` bigint NOT NULL AUTO_INCREMENT,
                  `trace_id` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
                  `date` datetime NOT NULL,
                  `code` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
                  `endpoint` varchar(300) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
                  `headers` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
                  `request` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
                  `response` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
                  `message` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
                  PRIMARY KEY (`id`),
                  UNIQUE KEY `trace_id_UNIQUE` (`trace_id`),
                  KEY `trace_order` (`trace_id`),
                  KEY `date_order` (`date`)
            )
```

Cada entrada se guarda automáticamente desde AuditServiceImpl
con traceId, request y response completos en formato JSON.

************************************************************************************************************************

## 👩‍💻 Requisitos técnicos

Componente	Versión recomendada
- Java	21
- Spring Boot	3.2.4
- R2DBC MySQL	0.8.2.RELEASE o 1.1.0
- Jakarta Validation	3.0.2
- Lombok	1.18.32


************************************************************************************************************************

## 💡 Beneficios de la arquitectura


- Capa transversal centralizada: validaciones, trazabilidad y auditoría comunes. 
- Código limpio y uniforme entre microservicios. 
- Compatible con WebFlux (100 % no bloqueante). 
- Fácil trazabilidad de errores por traceId. 
- Listo para integración con AWS, CloudWatch o ELK Stack.

************************************************************************************************************************

## 🧰 Comando de compilación

```terminalinput
            mvn clean install 
```

El artefacto quedará disponible en:

~/.m2/repository/com/sabueso/sabueso-core-lib/1.0.0/sabueso-core-lib-1.0.0.jar

************************************************************************************************************************

## 🔗 Autor



Sabueso Development Team
💼 Gerencia de Desarrollo e Integración
📅 Versión inicial: Octubre 2025
📦 Librería: sabueso-core-lib v1.0.0