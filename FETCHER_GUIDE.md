# Documentación Completa de Fetcher

## 📋 Tabla de Contenidos
1. [Configuración Inicial](#1-configuración-inicial)
2. [Métodos Básicos HTTP](#2-métodos-básicos-http)
3. [Cache Avanzado](#3-cache-avanzado)
4. [Retry y Timeout Personalizados](#4-retry-y-timeout-personalizados)
5. [Tipos de Body](#5-tipos-de-body)
6. [Gestión de Cache](#6-gestión-de-cache)
7. [Ejemplos Complejos](#7-ejemplos-completos)
8. [Mejores Prácticas](#8-mejores-prácticas)
9. [Troubleshooting](#9-troubleshooting)
10. [Referencia de API](#10-referencia-de-api)

************************************************************************************************************************
## 🎯 Resumen de Características


✅ HTTP Methods Completo: GET, POST, PUT, DELETE 

✅ Cache Multi-Estrategia: TTL, LRU, Caffeine

✅ Retry Automático: Configurable por llamada

✅ Timeout Configurable: Global y específico

✅ Parsing Automático: JSON a Clase/TypeReference

✅ Load Balancing: Soporte para lb://

✅ Multipart Support: Subida de archivos

✅ Form URL Encoded: Detección automática

✅ Error Handling: Excepciones específicas

✅ Thread-safe: Operaciones concurrentes seguras

✅ Spring Integration: Configuración fácil con Spring Boot

************************************************************************************************************************

## 1. Configuración Inicial

### 1.1 Configuración Spring Boot (Ya implementado en librería)
```java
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
    
    @Bean
    public Fetcher fetcher(
            @Qualifier("normalWebClientBuilder") WebClient.Builder normalBuilder,
            @Qualifier("loadBalancedWebClientBuilder") WebClient.Builder lbBuilder,
            ObjectMapper mapper) {
        return new Fetcher(normalBuilder, lbBuilder, mapper);
    }
}
```

************************************************************************************************************************


### 1.2 Configuración por Defecto
```java
@Service
public class MyService {
    private final Fetcher fetcher; //<-Necesario

    public MyService(Fetcher fetcher) {//Se inicializa fetcher en constructor de tu clase
        this.fetcher = fetcher;

        // Habilitar cache (solo si lo quiere)
        fetcher.enableCaffeineCache(true);
        fetcher.enableTtlCache(true);

        // Configurar valores por defecto (si no se configura toma timeout de 10s, retry de 3 intentos con backoff de 2s )
        fetcher.setDefaultTimeoutSeconds(30);
        fetcher.setDefaultRetry(3, 1000); // 3 intentos, 1s backoff
    }
}
```


************************************************************************************************************************

## 2. Métodos Básicos HTTP


### 2.1 GET Requests

```java
// GET simple
Mono<User> user = fetcher.get(
                "https://api.example.com/users/123",
                null,
                null,
                User.class
        );

// GET con headers y query params
Map<String, String> headers = Map.of(
        "Authorization", "Bearer token123",
        "X-Request-ID", UUID.randomUUID().toString()
);

Map<String, String> queryParams = Map.of(
        "page", "1",
        "limit", "20",
        "sort", "name"
);

Mono<List<User>> users = fetcher.get(
        "https://api.example.com/users",
        headers,
        queryParams,
        new TypeReference<List<User>>(){}
);
```

### 2.2 POST  Requests

```java
// POST con objeto
User newUser = new User("john@example.com", "John Doe");
Mono<User> created = fetcher.post(
        "https://api.example.com/users",
        newUser,
        Map.of("Content-Type", "application/json"),
        User.class
);

// POST con Map
Map<String, Object> loginData = Map.of(
        "email", "user@example.com",
        "password", "secret123"
);

Mono<AuthResponse> auth = fetcher.post(
        "https://api.example.com/auth/login",
        loginData,
        null,
        AuthResponse.class
);
```

### 2.3 PUT  Requests

```java
// PUT para actualizar
User updated = new User("john@updated.com", "John Updated");
Mono<User> result = fetcher.put(
        "https://api.example.com/users/123",
        updated,
        Map.of("Authorization", "Bearer token"),
        User.class
);
```

### 2.4 DELETE  Requests

```java
// DELETE simple
Mono<Void> delete = fetcher.delete(
                "https://api.example.com/users/456",
                Map.of("Authorization", "Bearer token"),
                Void.class
        );

// DELETE con respuesta
Mono<DeleteResponse> response = fetcher.delete(
        "https://api.example.com/products/789",
        null,
        DeleteResponse.class
);
```


************************************************************************************************************************

## 3. Cache Avanzado


### 3.1 Cache TTL

```java
// Habilitar
fetcher.enableTtlCache(true);

// Usar cache con TTL específico
Mono<Product> product = fetcher.cachedGet(
        "https://api.example.com/products/123",
        null,
        null,
        Product.class,
        Duration.ofMinutes(30) // Cache por 30 minutos
);
```

### 3.2 Cache LRU

```java
fetcher.enableLruCache(true);

// Automáticamente usa LRU para cachedGet/Put/etc
Mono<Weather> weather = fetcher.cachedGet(
        "https://api.weather.com/forecast/madrid",
        null,
        null,
        Weather.class,
        Duration.ofHours(1)
);
```

### 3.3 Cache Caffeine

```java
fetcher.enableCaffeineCache(true);

// Cache con diferentes TTLs según necesidades
Mono<StockQuote> quote = fetcher.cachedGet(
        "https://api.stocks.com/quote/AAPL",
        null,
        null,
        StockQuote.class,
        Duration.ofSeconds(15) // Datos frecuentes
);

Mono<CompanyProfile> profile = fetcher.cachedGet(
        "https://api.stocks.com/profile/AAPL",
        null,
        null,
        CompanyProfile.class,
        Duration.ofDays(1) // Datos estables
);
```


************************************************************************************************************************

## 4. Retry y Timeout Personalizados


### 4.1 Configuración por Llamada

```java
// GET con retry específico
Mono<CriticalData> data = fetcher.get(
                "https://critical.api.com/data",
                Map.of("API-Key", "my-key"),
                null,
                CriticalData.class,
                5,      // maxRetries
                2000,   // backoffMillis
                30      // timeoutSeconds
        );

// POST con configuración agresiva
Mono<PaymentResult> payment = fetcher.post(
        "https://payments.api.com/process",
        paymentData,
        Map.of("Authorization", "Bearer token"),
        PaymentResult.class,
        3,    // retries
        500,  // backoff
        10    // timeout
);
```

### 4.2 Cache con Retry Personalizado

```java
Mono<Catalog> catalog = fetcher.cachedGet(
        "https://api.store.com/catalog",
        null,
        Map.of("category", "electronics"),
        Catalog.class,
        Duration.ofHours(6), // TTL
        3,    // retries
        1000, // backoff
        5     // timeout
);
```

************************************************************************************************************************

## 5. Tipos de Body


### 5.1 Form URL Encoded

```java
// Detección automática de form-urlencoded
String datosFormulario = "username=admin&password=secret&grant_type=password";
Mono<RespuestaToken> token = fetcher.post(
        "https://auth.ejemplo.com/token",
        datosFormulario,
        null,
        RespuestaToken.class
);

// Manual con headers
Mono<RespuestaToken> token2 = fetcher.post(
        "https://auth.ejemplo.com/token",
        datosFormulario,
        Map.of("Content-Type", "application/x-www-form-urlencoded"),
        RespuestaToken.class
);
```

### 5.2 Multipart (Archivos)

```java
// Multipart con archivo
Map<String, Object> multipart = new HashMap<>();
multipart.put("archivo", new File("/ruta/documento.pdf"));
        multipart.put("titulo", "Mi Documento");
multipart.put("descripcion", "Archivo importante");

Mono<ResultadoSubida> subida = fetcher.post(
        "https://api.ejemplo.com/subir",
        multipart,
        Map.of("Authorization", "Bearer token"),
        ResultadoSubida.class
);

// Multipart con múltiples archivos y bytes
Map<String, Object> archivos = new HashMap<>();
archivos.put("avatar", Files.readAllBytes(Paths.get("avatar.jpg")));
        archivos.put("cv", new File("curriculum.pdf"));
        archivos.put("metadata", "{\"tipo\":\"solicitud\"}");

Mono<ResultadoSolicitud> solicitud = fetcher.post(
        "https://api.trabajos.com/solicitar",
        archivos,
        null,
        ResultadoSolicitud.class
);
```

### 5.3 JSON Objects

```java
// Objeto Java serializado automáticamente
public class Order {
    private List<OrderItem> items;
    private Address shipping;
    private Payment payment;
}

Order order = new Order(items, address, payment);
Mono<OrderConfirmation> confirmation = fetcher.post(
        "https://api.store.com/orders",
        order,
        Map.of("Content-Type", "application/json"),
        OrderConfirmation.class
);
```

### 5.4 Raw String y Otros Formatos

```java
// XML
String xmlBody = """
                <solicitud>
                    <accion>crear</accion>
                    <usuario>
                        <nombre>Juan</nombre>
                        <email>juan@ejemplo.com</email>
                    </usuario>
                </solicitud>""";

Mono<String> respuesta = fetcher.post(
        "https://api.ejemplo.com/xml-endpoint",
        xmlBody,
        Map.of("Content-Type", "application/xml"),
        String.class
);

// Texto plano
Mono<String> texto = fetcher.postAsString(
        "https://api.ejemplo.com/texto",
        "contenido en texto plano",
        Map.of("Content-Type", "text/plain")
);
```

************************************************************************************************************************

## 6. Gestión de Cache


### 6.1 Limpieza de Cache

```java
// Limpiar caches individuales
fetcher.clearTtlCache();
fetcher.clearLruCache();
fetcher.clearCaffeineCache();

// Limpiar todos los caches
fetcher.resetCache();

// Limpieza después de operaciones de escritura
public Mono<Void> updateProduct(String id, ProductUpdate update) {
    return fetcher.put(
            "https://api.example.com/products/" + id,
            update,
            null,
            Void.class
    ).doOnSuccess(v -> {
        fetcher.resetCache(); // Invalidar cache
        log.info("Cache cleared after product update");
    });
}
```

### 6.2 Estadísticas

```java
// Obtener estadísticas de uso
Map<String, Object> stats = fetcher.getCacheStats();

// Ejemplo de uso
@Scheduled(fixedRate = 300000) // Cada 5 minutos
public void logCacheStats() {
    Map<String, Object> stats = fetcher.getCacheStats();
    log.info("Cache statistics: {}", stats);

    // Alerta si el cache LRU está casi lleno
    if (stats.containsKey("lruCacheSize")) {
        int size = (int) stats.get("lruCacheSize");
        if (size > 90) { // 90% de capacidad
            log.warn("LRU cache nearing capacity: {}/100", size);
        }
    }
}
```

************************************************************************************************************************

## 7. Ejemplos Complejos


### 7.1 Servicio de Productos con Cache

```java
@Service
@Slf4j
public class ProductService {

    private final Fetcher fetcher;

    public ProductService(Fetcher fetcher) {
        this.fetcher = fetcher;
        fetcher.enableCaffeineCache(true);
        fetcher.setDefaultRetry(3, 500);
    }

    public Mono<Product> getProduct(String id) {
        return fetcher.cachedGet(
                "https://api.store.com/products/" + id,
                null,
                null,
                Product.class,
                Duration.ofMinutes(15)
        ).doOnError(e ->
                log.error("Failed to fetch product {}", id, e)
        );
    }

    public Mono<List<Product>> searchProducts(String query, int page) {
        return fetcher.cachedGet(
                "https://api.store.com/products/search",
                null,
                Map.of("q", query, "page", String.valueOf(page)),
                new TypeReference<List<Product>>(){},
                Duration.ofMinutes(5)
        );
    }

    public Mono<Product> createProduct(ProductCreateRequest request) {
        return fetcher.post(
                "https://api.store.com/products",
                request,
                Map.of(
                        "Authorization", "Bearer " + getToken(),
                        "Idempotency-Key", UUID.randomUUID().toString()
                ),
                Product.class
        ).doOnSuccess(product -> {
            fetcher.resetCache(); // Invalidar cache
            log.info("Product created: {}", product.getId());
        });
    }
}
```

### 7.2 Cliente de Weather API con Fallback

```java
@Component
@Slf4j
public class WeatherClient {

    private final Fetcher fetcher;
    private final Map<String, WeatherData> fallbackCache = new ConcurrentHashMap<>();

    public WeatherClient(Fetcher fetcher) {
        this.fetcher = fetcher;
        fetcher.enableCaffeineCache(true);
        fetcher.setDefaultTimeoutSeconds(10);
    }

    public Mono<WeatherData> getWeather(String city, String country) {
        String cacheKey = city + "_" + country;

        return fetcher.cachedGet(
                "https://api.weather.com/v1/forecast",
                Map.of("API-Key", System.getenv("WEATHER_API_KEY")),
                Map.of("city", city, "country", country, "units", "metric"),
                WeatherData.class,
                Duration.ofMinutes(30)
        ).onErrorResume(e -> {
            log.warn("Weather API failed for {}, using fallback", cacheKey, e);
            return getFallbackWeather(cacheKey);
        }).doOnSuccess(weather ->
                fallbackCache.put(cacheKey, weather)
        );
    }

    private Mono<WeatherData> getFallbackWeather(String cacheKey) {
        WeatherData cached = fallbackCache.get(cacheKey);
        if (cached != null) {
            log.info("Using cached fallback for {}", cacheKey);
            return Mono.just(cached);
        }

        // Datos por defecto
        WeatherData defaultWeather = new WeatherData(
                cacheKey.split("_")[0],
                20.0,
                "Partly Cloudy",
                60.0
        );

        return Mono.just(defaultWeather);
    }
}
```

### 7.3 Microservicio con Load Balancing

```java
@Service
public class InventoryClient {

    private final Fetcher fetcher;

    public InventoryClient(Fetcher fetcher) {
        this.fetcher = fetcher;
    }

    // Usar "lb://" para load balancing de Spring Cloud
    public Mono<Inventory> checkInventory(String productId) {
        return fetcher.cachedGet(
                "lb://inventory-service/api/inventory/" + productId,
                null,
                null,
                Inventory.class,
                Duration.ofSeconds(30) // Cache corto para inventario
        );
    }

    public Mono<Reservation> reserveItems(String productId, int quantity) {
        Map<String, Object> body = Map.of(
                "productId", productId,
                "quantity", quantity,
                "reservationId", UUID.randomUUID().toString()
        );

        return fetcher.post(
                "lb://inventory-service/api/reservations",
                body,
                Map.of("Content-Type", "application/json"),
                Reservation.class,
                3,    // Retry para operaciones críticas
                1000, // 1 segundo backoff
                30    // 30 segundos timeout
        );
    }
}
```

### 7.4 Procesamiento Batch con Retry

```java
@Component
@Slf4j
public class BatchProcessor {

    private final Fetcher fetcher;

    public BatchProcessor(Fetcher fetcher) {
        this.fetcher = fetcher;
        fetcher.setDefaultRetry(5, 1000);
        fetcher.setDefaultTimeoutSeconds(120);
    }

    public Flux<ProcessResult> processBatch(List<BatchItem> items) {
        return Flux.fromIterable(items)
                .flatMap(this::processItem, 10) // 10 concurrentes
                .doOnNext(result ->
                        log.info("Processed item {}: {}", result.getItemId(), result.getStatus())
                )
                .doOnError(e ->
                        log.error("Batch processing error", e)
                );
    }

    private Mono<ProcessResult> processItem(BatchItem item) {
        return fetcher.post(
                "https://api.processor.com/batch/process",
                item,
                Map.of(
                        "X-Batch-ID", UUID.randomUUID().toString(),
                        "Content-Type", "application/json"
                ),
                ProcessResult.class
        ).retryWhen(Retry.backoff(3, Duration.ofSeconds(2))
                .doBeforeRetry(retrySignal ->
                        log.warn("Retrying item {} (attempt {})",
                                item.getId(),
                                retrySignal.totalRetries() + 1)
                )
        ).onErrorResume(e -> {
            log.error("Failed to process item {}: {}", item.getId(), e.getMessage());
            return Mono.just(new ProcessResult(item.getId(), "FAILED", e.getMessage()));
        });
    }
}
```

### 7.5 API Client con Circuit Breaker

```java
@Component
public class PaymentClient {

    private final Fetcher fetcher;
    private final CircuitBreaker circuitBreaker;

    public PaymentClient(Fetcher fetcher) {
        this.fetcher = fetcher;

        // Configurar Circuit Breaker
        this.circuitBreaker = CircuitBreaker.of("payment-api",
                CircuitBreakerConfig.custom()
                        .failureRateThreshold(50) // 50% failures
                        .waitDurationInOpenState(Duration.ofSeconds(30))
                        .permittedNumberOfCallsInHalfOpenState(5)
                        .slidingWindowSize(20)
                        .build());
    }

    public Mono<PaymentResponse> processPayment(PaymentRequest request) {
        return Mono.defer(() ->
                        fetcher.post(
                                "https://api.payments.com/v1/charge",
                                request,
                                Map.of(
                                        "Authorization", "Bearer " + getPaymentToken(),
                                        "Idempotency-Key", request.getIdempotencyKey()
                                ),
                                PaymentResponse.class,
                                2,    // retries
                                500,  // backoff
                                15    // timeout
                        )
                ).transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .doOnSuccess(response ->
                        log.info("Payment processed: {}", response.getTransactionId())
                )
                .doOnError(e ->
                        log.error("Payment failed: {}", e.getMessage())
                );
    }
}
```



************************************************************************************************************************

## 8. Mejores Prácticas


### 8.1 Configuración de Timeouts

```java
// APIs internas (rápidas)
fetcher.setDefaultTimeoutSeconds(5);

// APIs externas (más lentas)
fetcher.setDefaultTimeoutSeconds(30);

// Operaciones batch (muy largas)
fetcher.post(url, body, headers, Response.class, 3, 1000, 300); // 5 minutos
```

### 8.2 Estrategias de Cache

```java
// Datos estáticos (raramente cambian)
Duration.ofDays(1); // 24 horas

// Datos semi-estáticos (cambian ocasionalmente)
Duration.ofHours(6); // 6 horas

// Datos dinámicos (cambian frecuentemente)
Duration.ofMinutes(5); // 5 minutos

// Datos en tiempo real (no cachear)
// No usar cachedGet/Put/etc
```

### 8.3 Manejo de Errores

```java
public Mono<Data> fetchWithErrorHandling(String url) {
    return fetcher.get(url, headers, params, Data.class)
        .doOnError(RemoteFetchException.class, e -> {
            // Manejo específico por código de estado
            switch (e.getStatusCode().value()) {
                case 401:
                    log.warn("Unauthorized, refreshing token");
                    refreshToken();
                    break;
                case 429:
                    log.warn("Rate limited, backing off");
                    // Implementar backoff exponencial
                    break;
                case 500:
                case 502:
                case 503:
                case 504:
                    log.error("Server error: {}", e.getMessage());
                    break;
            }
        })
        .onErrorResume(e -> {
            // Fallback genérico
            log.error("Failed to fetch data, using default", e);
            return Mono.just(Data.getDefault());
        });
}
```

### 8.4 Logging y Monitoring

```java
// Logging detallado
public Mono<Response> fetchWithLogging(String url) {
    long startTime = System.currentTimeMillis();
    
    return fetcher.get(url, headers, params, Response.class)
        .doOnSubscribe(s -> 
            log.info("Starting request to {}", url)
        )
        .doOnSuccess(r -> {
            long duration = System.currentTimeMillis() - startTime;
            log.info("Request to {} completed in {}ms", url, duration);
        })
        .doOnError(e -> {
            long duration = System.currentTimeMillis() - startTime;
            log.error("Request to {} failed after {}ms: {}", 
                url, duration, e.getMessage());
        });
}

// Métricas con Micrometer
@Timed(value = "api.fetch.duration", description = "API fetch duration")
public Mono<Response> fetchWithMetrics(String url) {
    return fetcher.get(url, headers, params, Response.class);
}
```

### 8.5 Seguridad

```java
// Headers de seguridad recomendados
public Map<String, String> crearHeadersSeguros(String token) {
    return Map.of(
            "Authorization", "Bearer " + token,
            "X-Request-ID", UUID.randomUUID().toString(),
            "X-Correlation-ID", obtenerCorrelationId(),
            "User-Agent", "MiApp/1.0",
            "Accept", "application/json",
            "Accept-Encoding", "gzip, deflate"
    );
}

// Headers para operaciones idempotentes
public Map<String, String> crearHeadersIdempotentes(String token) {
    return Map.of(
            "Idempotency-Key", UUID.randomUUID().toString(),
            "Authorization", "Bearer " + token,
            "X-Request-ID", UUID.randomUUID().toString()
    );
}

// Validación de URLs
public Mono<Respuesta> obtenerValidado(String url) {
    if (!esUrlValida(url)) {
        return Mono.error(new IllegalArgumentException("URL inválida"));
    }

    if (!esUrlPermitida(url)) {
        return Mono.error(new SecurityException("URL no permitida"));
    }

    return fetcher.get(url, headers, params, Respuesta.class);
}
```


************************************************************************************************************************

## 9. Troubleshooting


### 9.1 Problemas Comunes

**Cache no funciona**

```java
// Verificar que el cache esté habilitado
fetcher.enableCaffeineCache(true);

// Verificar logging de hits/misses
// Agregar en Fetcher.cachedRequest():
log.debug("Cache {} for key: {}", hit ? "HIT" : "MISS", key);
```

**Timeout Exceptions**

```java
// Aumentar timeout
fetcher.setDefaultTimeoutSeconds(60);

// O específico por llamada
fetcher.get(url, headers, params, Response.class, 3, 1000, 60);

// Verificar red y latencia de API
```

**JSON Parsing Errors**

```java
// 1. Verificar tipo de retorno
// Usar TypeReference para tipos genéricos
new TypeReference<List<Usuario>>(){}
        new TypeReference<Map<String, Object>>(){}

// 2. Loggear respuesta JSON
Mono<String> rawJson = fetcher.getAsString(url, headers, params)
        .doOnNext(json -> log.debug("JSON recibido: {}", json));

// 3. Usar clase DTO intermedia
public class RespuestaGenerica {
    private String rawJson;
    // getters/setters
}

Mono<RespuestaGenerica> resp = fetcher.get(
        url, headers, params, RespuestaGenerica.class
);
```

**Memory Leaks**

```java
// Limitar tamaño de cache
@Scheduled(fixedRate = 3600000) // Cada hora
public void cleanupCache() {
    fetcher.resetCache();
    log.info("Cache cleaned");
}

// Monitorear uso de memoria
Runtime runtime = Runtime.getRuntime();
long usedMemory = runtime.totalMemory() - runtime.freeMemory();
log.info("Memory usage: {} MB", usedMemory / 1024 / 1024);
```

### 9.2 Debugging

```java
// Configuración de desarrollo
@Profile("dev")
@Configuration
@Slf4j
public class ConfiguracionDesarrollo {

    @PostConstruct
    public void configurarDebug() {
        // Habilitar todos los caches para debugging
        System.setProperty("logging.level.com.sabueso.core.fetcher", "TRACE");

        // Log detallado de WebClient
        System.setProperty("reactor.netty.http.client.Wiretap", "true");
    }
}

// Interceptor para logging
@Component
@Slf4j
public class InterceptorLogging implements WebClientFilter {

    @Override
    public Mono<ClientResponse> filter(ClientRequest request, ExchangeFunction next) {
        long inicio = System.currentTimeMillis();

        log.info(">>> Request: {} {}", request.method(), request.url());
        request.headers().forEach((name, values) ->
                values.forEach(value -> log.debug("    {}: {}", name, value))
        );

        return next.exchange(request)
                .doOnNext(response -> {
                    long duracion = System.currentTimeMillis() - inicio;
                    log.info("<<< Response: {} ({}ms)",
                            response.statusCode(), duracion);
                })
                .doOnError(e -> {
                    long duracion = System.currentTimeMillis() - inicio;
                    log.error("!!! Error después de {}ms: {}", duracion, e.getMessage());
                });
    }
}
```


************************************************************************************************************************

# 10. Referencia de API

## 10.1 Métodos Principales

| Método | Descripción | Parámetros | Retorno | Ejemplo |
|--------|-------------|------------|---------|---------|
| **`get()`** | GET request básico | `(String url, Map<String,String> headers, Map<String,String> queryParams, Class<T> clazz)` | `Mono<T>` | `get("https://api.com/data", headers, params, User.class)` |
| **`get()` con TypeReference** | GET request con tipo genérico | `(String url, Map<String,String> headers, Map<String,String> queryParams, TypeReference<T> typeRef)` | `Mono<T>` | `get("https://api.com/users", null, null, new TypeReference<List<User>>(){})` |
| **`post()`** | POST request básico | `(String url, Object body, Map<String,String> headers, Class<T> clazz)` | `Mono<T>` | `post("https://api.com/users", userData, headers, User.class)` |
| **`put()`** | PUT request básico | `(String url, Object body, Map<String,String> headers, Class<T> clazz)` | `Mono<T>` | `put("https://api.com/users/123", updatedData, headers, User.class)` |
| **`delete()`** | DELETE request básico | `(String url, Map<String,String> headers, Class<T> clazz)` | `Mono<T>` | `delete("https://api.com/users/456", headers, Void.class)` |
| **`cachedGet()`** | GET con cache | `(String url, Map<String,String> headers, Map<String,String> queryParams, Class<T> clazz, Duration ttl)` | `Mono<T>` | `cachedGet("https://api.com/data", null, null, Data.class, Duration.ofMinutes(5))` |
| **`cachedPost()`** | POST con cache | `(String url, Object body, Map<String,String> headers, Class<T> clazz, Duration ttl)` | `Mono<T>` | `cachedPost("https://api.com/process", data, headers, Result.class, Duration.ofHours(1))` |
| **`getAsString()`** | GET que retorna String | `(String url, Map<String,String> headers, Map<String,String> queryParams)` | `Mono<String>` | `getAsString("https://api.com/xml", null, null)` |
| **`postAsString()`** | POST que retorna String | `(String url, Object body, Map<String,String> headers)` | `Mono<String>` | `postAsString("https://api.com/process", xmlData, headers)` |
| **`getAsBytes()`** | GET que retorna bytes | `(String url, Map<String,String> headers, Map<String,String> queryParams)` | `Mono<byte[]>` | `getAsBytes("https://api.com/file.pdf", null, null)` |
| **`exchangeRaw()`** | Request sin parsear | `(String url, HttpMethod method, Map<String,String> headers, Map<String,String> queryParams, Object body)` | `Mono<WebClient.ResponseSpec>` | `exchangeRaw("https://api.com/data", HttpMethod.GET, headers, null, null)` |

## 10.2 Métodos con Retry/Timeout Personalizado

| Método | Descripción | Parámetros Adicionales | Ejemplo |
|--------|-------------|------------------------|---------|
| **`get()` con retry** | GET con configuración específica | `(..., int maxRetries, int backoffMillis, int timeoutSeconds)` | `get(url, headers, params, User.class, 3, 1000, 30)` |
| **`post()` con retry** | POST con configuración específica | `(..., int maxRetries, int backoffMillis, int timeoutSeconds)` | `post(url, body, headers, Result.class, 5, 2000, 60)` |
| **`cachedGet()` con retry** | GET cached con configuración | `(..., Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds)` | `cachedGet(url, headers, params, Data.class, Duration.ofMinutes(10), 3, 1000, 30)` |

## 10.3 Métodos de Configuración

| Método | Descripción | Valores por Defecto | Ejemplo |
|--------|-------------|---------------------|---------|
| **`enableTtlCache(boolean)`** | Habilita/deshabilita cache TTL | `false` | `fetcher.enableTtlCache(true)` |
| **`enableLruCache(boolean)`** | Habilita/deshabilita cache LRU | `false` | `fetcher.enableLruCache(true)` |
| **`enableCaffeineCache(boolean)`** | Habilita/deshabilita cache Caffeine | `false` | `fetcher.enableCaffeineCache(true)` |
| **`setDefaultTimeoutSeconds(int)`** | Configura timeout global | `10` segundos | `fetcher.setDefaultTimeoutSeconds(30)` |
| **`setDefaultRetry(int, int)`** | Configura retry global | `3` intentos, `2000ms` backoff | `fetcher.setDefaultRetry(5, 1000)` |

## 10.4 Métodos de Gestión de Cache

| Método | Descripción | Ejemplo |
|--------|-------------|---------|
| **`clearTtlCache()`** | Limpia completamente el cache TTL | `fetcher.clearTtlCache()` |
| **`clearLruCache()`** | Limpia completamente el cache LRU | `fetcher.clearLruCache()` |
| **`clearCaffeineCache()`** | Limpia completamente el cache Caffeine | `fetcher.clearCaffeineCache()` |
| **`resetCache()`** | Limpia todos los caches habilitados | `fetcher.resetCache()` |
| **`getCacheStats()`** | Obtiene estadísticas de uso de cache | `Map<String, Object> stats = fetcher.getCacheStats()` |

## 10.5 Métodos Utilitarios

| Método | Descripción | Ejemplo |
|--------|-------------|---------|
| **`mapToFormUrlEncoded(Map<String, String>)`** | Convierte Map a string form-urlencoded | `String encoded = Fetcher.mapToFormUrlEncoded(data)` |
| **`getWithResponse()`** | GET con respuesta completa (headers + status) | `Mono<ResponseEntity<String>> response = fetcher.getWithResponse(url, headers, params)` |
| **`postWithResponse()`** | POST con respuesta completa | `Mono<ResponseEntity<String>> response = fetcher.postWithResponse(url, body, headers)` |

## 10.6 Clase RemoteFetchException

| Campo/Método | Descripción | Ejemplo |
|-------------|-------------|---------|
| **Constructor** | `RemoteFetchException(HttpStatusCode statusCode, String body)` | `throw new RemoteFetchException(HttpStatus.NOT_FOUND, "Resource not found")` |
| **`getStatusCode()`** | Retorna el código HTTP de error | `HttpStatusCode status = ex.getStatusCode()` |
| **`getMessage()`** | Mensaje de error incluyendo status y body | `String errorMsg = ex.getMessage()` |



************************************************************************************************************************

## 💠 INFO

📁 Archivo: Fetcher.java

📦 Dependencias: Spring WebFlux, Jackson, Caffeine, Reactor

🚀 Uso: Inyectar Fetcher y usar métodos según necesidades

🔧 Mantenimiento: Revisar logs y estadísticas periódicamente
