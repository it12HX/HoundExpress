package com.sabueso.core.fetcher;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Cache;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;
import org.springframework.core.io.Resource;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.core.io.FileSystemResource;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import java.io.File;

/**
 * Servicio genérico para realizar peticiones HTTP usando WebClient con soporte de:
 * <ul>
 *     <li>Caching: TTL, LRU y Caffeine</li>
 *     <li>Retries automáticos</li>
 *     <li>Timeout configurable</li>
 *     <li>Parseo automático de JSON a clases o TypeReference</li>
 *     <li>Soporte para diferentes formatos de respuesta (JSON, XML, texto, binario)</li>
 * </ul>
 *
 * <pre>{@code
 * // GET simple
 * Mono<MyResponse> response = fetcher.get("https://api.example.com/data", null, null, MyResponse.class);
 *
 * // POST con body y headers
 * Map<String,String> headers = Map.of("Authorization","Bearer token");
 * Mono<MyResponse> response2 = fetcher.post("https://api.example.com/save", bodyObj, headers, MyResponse.class);
 *
 * // GET con cache TTL 5 minutos
 * Mono<MyResponse> cachedResponse = fetcher.cachedGet(
 *     "https://api.example.com/data",
 *     null,
 *     null,
 *     new TypeReference<MyResponse>(){},
 *     Duration.ofMinutes(5)
 * );
 *
 * // GET como String (para XML, HTML, texto plano)
 * Mono<String> xmlResponse = fetcher.getAsString("https://example.com/data.xml", null, null);
 *
 * // GET como bytes (para imágenes, PDFs)
 * Mono<byte[]> pdfResponse = fetcher.getAsBytes("https://example.com/document.pdf", null, null);
 *
 * // GET con respuesta completa (headers + status)
 * Mono<ResponseEntity<String>> fullResponse = fetcher.getWithResponse(
 *     "https://api.example.com/data",
 *     Map.of("Accept", "application/xml"),
 *     null
 * );
 * }</pre>
 */
@Slf4j
@Service
public class Fetcher {

    private static final Integer DEFAULT_TIMES_TO_RETRY = 3;
    private static final Integer DEFAULT_SECONDS_TO_RETRY = 2;
    private static final Pattern FORM_URLENCODED_PATTERN = Pattern.compile("^[^=\\s]+=[^&\\s]+(?:&[^=\\s]+=[^&\\s]+)*$");

    private final WebClient normalClient;
    private final WebClient lbClient;
    private final ObjectMapper mapper;

    // ====== Cache flags ======
    private boolean enableTtlCache = false;
    private boolean enableLruCache = false;
    private boolean enableCaffeineCache = false;

    // ====== Caches ======
    private final SimpleTtlCache<String> ttlCache = new SimpleTtlCache<>();
    private final Map<String, String> lruCache = Collections.synchronizedMap(new LinkedHashMap<String, String>(100, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 100;
        }
    });
    private final Cache<String, String> caffeineCache = Caffeine.newBuilder()
            .maximumSize(500)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();

    // ====== Default Retry/Timeout ======
    private Duration defaultTimeout = Duration.ofSeconds(10);
    private Retry defaultRetry = Retry.backoff(DEFAULT_TIMES_TO_RETRY, Duration.ofSeconds(DEFAULT_SECONDS_TO_RETRY))
            .filter(this::shouldRetry);

    // ====== No retry status codes ======
    private final Set<Integer> noRetryStatusCodes = new HashSet<>(Arrays.asList(400, 401, 403, 404, 405, 409, 422));

    public Fetcher(
            @Qualifier("normalWebClientBuilder") WebClient.Builder normalBuilder,
            @Qualifier("loadBalancedWebClientBuilder") WebClient.Builder lbBuilder,
            ObjectMapper mapper
    ) {
        this.normalClient = normalBuilder.build();
        this.lbClient = lbBuilder.build();
        this.mapper = Objects.requireNonNull(mapper);
    }

    @PostConstruct
    private void init() {
        log.info("FetchService initialized (normalClient={}, lbClient={})", normalClient != null, lbClient != null);
    }

    // ================== Cache setters ==================
    public void enableTtlCache(boolean enable) { this.enableTtlCache = enable; }
    public void enableLruCache(boolean enable) { this.enableLruCache = enable; }
    public void enableCaffeineCache(boolean enable) { this.enableCaffeineCache = enable; }

    // ================== Default Retry/Timeout ==================
    public void setDefaultTimeoutSeconds(int seconds) { this.defaultTimeout = Duration.ofSeconds(seconds); }

    public void setDefaultRetry(int maxRetries, int backoffMillis) {
        this.defaultRetry = buildRetry(maxRetries, backoffMillis);
    }

    public void setNoRetryStatusCodes(Set<Integer> statusCodes) {
        this.noRetryStatusCodes.clear();
        this.noRetryStatusCodes.addAll(statusCodes);
    }

    // ================== Retry helper methods ==================
    private boolean shouldRetry(Throwable throwable) {
        // No reintentar para errores 4xx específicos (excepto 429 - Too Many Requests)
        if (throwable instanceof RemoteFetchException rfe) {
            int status = rfe.getStatusCode().value();
            // Solo reintentar para errores 5xx y 429
            return status >= 500 || status == 429;
        }
        // Para otras excepciones (como timeout, conexión) sí reintentar
        return true;
    }

    private Retry buildRetry(int maxRetries, int backoffMillis) {
        return Retry.backoff(maxRetries, Duration.ofMillis(backoffMillis))
                .filter(this::shouldRetry);
    }

    // ================== GET / POST / PUT / DELETE (JSON parseado) ==================

    public <T> Mono<T> get(String url, @Nullable Map<String, String> headers, @Nullable Map<String, String> queryParams, @Nullable Class<T> clazz) {
        return exchangeGeneric(url, HttpMethod.GET, headers, queryParams, null, clazz, null, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> get(String url, @Nullable Map<String, String> headers, @Nullable Map<String, String> queryParams, TypeReference<T> typeRef) {
        return exchangeGeneric(url, HttpMethod.GET, headers, queryParams, null, null, typeRef, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> post(String url, @Nullable Object body, @Nullable Map<String, String> headers, @Nullable Class<T> clazz) {
        return exchangeGeneric(url, HttpMethod.POST, headers, null, body, clazz, null, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> post(String url, @Nullable Object body, @Nullable Map<String, String> headers, TypeReference<T> typeRef) {
        return exchangeGeneric(url, HttpMethod.POST, headers, null, body, null, typeRef, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> put(String url, @Nullable Object body, @Nullable Map<String, String> headers, @Nullable Class<T> clazz) {
        return exchangeGeneric(url, HttpMethod.PUT, headers, null, body, clazz, null, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> put(String url, @Nullable Object body, @Nullable Map<String, String> headers, TypeReference<T> typeRef) {
        return exchangeGeneric(url, HttpMethod.PUT, headers, null, body, null, typeRef, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> delete(String url, @Nullable Map<String, String> headers, @Nullable Class<T> clazz) {
        return exchangeGeneric(url, HttpMethod.DELETE, headers, null, null, clazz, null, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> delete(String url, @Nullable Map<String, String> headers, TypeReference<T> typeRef) {
        return exchangeGeneric(url, HttpMethod.DELETE, headers, null, null, null, typeRef, defaultTimeout, defaultRetry);
    }

    // ================== Overloads GET/POST/PUT/DELETE normales con retry/timeout por llamada ==================

    public <T> Mono<T> get(String url, Map<String,String> headers, Map<String,String> queryParams,
                           Class<T> clazz, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.GET, headers, queryParams, null, clazz, null,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> get(String url, Map<String,String> headers, Map<String,String> queryParams,
                           TypeReference<T> typeRef, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.GET, headers, queryParams, null, null, typeRef,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> post(String url, Object body, Map<String,String> headers,
                            Class<T> clazz, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.POST, headers, null, body, clazz, null,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> post(String url, Object body, Map<String,String> headers,
                            TypeReference<T> typeRef, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.POST, headers, null, body, null, typeRef,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> put(String url, Object body, Map<String,String> headers,
                           Class<T> clazz, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.PUT, headers, null, body, clazz, null,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> put(String url, Object body, Map<String,String> headers,
                           TypeReference<T> typeRef, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.PUT, headers, null, body, null, typeRef,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> delete(String url, Map<String,String> headers,
                              Class<T> clazz, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.DELETE, headers, null, null, clazz, null,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> delete(String url, Map<String,String> headers,
                              TypeReference<T> typeRef, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeGeneric(url, HttpMethod.DELETE, headers, null, null, null, typeRef,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    // ================== Métodos para respuestas sin parsear ==================

    /**
     * Obtiene la respuesta completa sin parsear (útil para manejar diferentes Content-Types)
     * @return ResponseSpec que puedes transformar a String, byte[], etc.
     */
    public Mono<WebClient.ResponseSpec> exchangeRaw(String url, HttpMethod method,
                                                    @Nullable Map<String, String> headers,
                                                    @Nullable Map<String, String> queryParams,
                                                    @Nullable Object body) {
        return exchangeRaw(url, method, headers, queryParams, body, defaultTimeout, defaultRetry);
    }

    /**
     * Obtiene la respuesta completa sin parsear con timeout/retry personalizados
     */
    public Mono<WebClient.ResponseSpec> exchangeRaw(String url, HttpMethod method,
                                                    @Nullable Map<String, String> headers,
                                                    @Nullable Map<String, String> queryParams,
                                                    @Nullable Object body,
                                                    int maxRetries, int backoffMillis, int timeoutSeconds) {
        return exchangeRaw(url, method, headers, queryParams, body,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    /**
     * GET que retorna el body como String (no parsea a JSON)
     */
    public Mono<String> getAsString(String url, @Nullable Map<String, String> headers,
                                    @Nullable Map<String, String> queryParams) {
        return exchangeRaw(url, HttpMethod.GET, headers, queryParams, null)
                .flatMap(resp -> resp.bodyToMono(String.class));
    }

    /**
     * GET que retorna el body como byte[]
     */
    public Mono<byte[]> getAsBytes(String url, @Nullable Map<String, String> headers,
                                   @Nullable Map<String, String> queryParams) {
        return exchangeRaw(url, HttpMethod.GET, headers, queryParams, null)
                .flatMap(resp -> resp.bodyToMono(byte[].class));
    }

    /**
     * POST que retorna el body como String
     */
    public Mono<String> postAsString(String url, @Nullable Object body,
                                     @Nullable Map<String, String> headers) {
        return exchangeRaw(url, HttpMethod.POST, headers, null, body)
                .flatMap(resp -> resp.bodyToMono(String.class));
    }

    /**
     * GET con respuesta completa incluyendo headers y status
     */
    public Mono<ResponseEntity<String>> getWithResponse(String url,
                                                        @Nullable Map<String, String> headers,
                                                        @Nullable Map<String, String> queryParams) {
        return exchangeRaw(url, HttpMethod.GET, headers, queryParams, null)
                .flatMap(resp -> resp.toEntity(String.class));
    }

    /**
     * POST con respuesta completa incluyendo headers y status
     */
    public Mono<ResponseEntity<String>> postWithResponse(String url, @Nullable Object body,
                                                         @Nullable Map<String, String> headers) {
        return exchangeRaw(url, HttpMethod.POST, headers, null, body)
                .flatMap(resp -> resp.toEntity(String.class));
    }

    // ================== Cached Requests (JSON parseado) ==================

    public <T> Mono<T> cachedGet(String url, @Nullable Map<String, String> headers, @Nullable Map<String, String> queryParams,
                                 @Nullable Class<T> clazz, Duration ttl) {
        return cachedRequest("GET", url, headers, queryParams, null, clazz, null, ttl, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> cachedGet(String url, @Nullable Map<String, String> headers, @Nullable Map<String, String> queryParams,
                                 TypeReference<T> typeRef, Duration ttl) {
        return cachedRequest("GET", url, headers, queryParams, null, null, typeRef, ttl, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> cachedPost(String url, @Nullable Object body, @Nullable Map<String,String> headers,
                                  @Nullable Class<T> clazz, Duration ttl) {
        return cachedRequest("POST", url, headers, null, body, clazz, null, ttl, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> cachedPost(String url, @Nullable Object body, @Nullable Map<String,String> headers,
                                  TypeReference<T> typeRef, Duration ttl) {
        return cachedRequest("POST", url, headers, null, body, null, typeRef, ttl, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> cachedPut(String url, @Nullable Object body, @Nullable Map<String,String> headers,
                                 @Nullable Class<T> clazz, Duration ttl) {
        return cachedRequest("PUT", url, headers, null, body, clazz, null, ttl, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> cachedPut(String url, @Nullable Object body, @Nullable Map<String,String> headers,
                                 TypeReference<T> typeRef, Duration ttl) {
        return cachedRequest("PUT", url, headers, null, body, null, typeRef, ttl, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> cachedDelete(String url, @Nullable Map<String,String> headers,
                                    @Nullable Class<T> clazz, Duration ttl) {
        return cachedRequest("DELETE", url, headers, null, null, clazz, null, ttl, defaultTimeout, defaultRetry);
    }

    public <T> Mono<T> cachedDelete(String url, @Nullable Map<String,String> headers,
                                    TypeReference<T> typeRef, Duration ttl) {
        return cachedRequest("DELETE", url, headers, null, null, null, typeRef, ttl, defaultTimeout, defaultRetry);
    }

    // ================== Cached Requests con retry/timeout personalizados ==================

    public <T> Mono<T> cachedGet(String url, Map<String,String> headers, Map<String,String> queryParams,
                                 Class<T> clazz, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("GET", url, headers, queryParams, null, clazz, null, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> cachedGet(String url, Map<String,String> headers, Map<String,String> queryParams,
                                 TypeReference<T> typeRef, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("GET", url, headers, queryParams, null, null, typeRef, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> cachedPost(String url, Object body, Map<String,String> headers,
                                  Class<T> clazz, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("POST", url, headers, null, body, clazz, null, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> cachedPost(String url, Object body, Map<String,String> headers,
                                  TypeReference<T> typeRef, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("POST", url, headers, null, body, null, typeRef, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> cachedPut(String url, Object body, Map<String,String> headers,
                                 Class<T> clazz, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("PUT", url, headers, null, body, clazz, null, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> cachedPut(String url, Object body, Map<String,String> headers,
                                 TypeReference<T> typeRef, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("PUT", url, headers, null, body, null, typeRef, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> cachedDelete(String url, Map<String,String> headers,
                                    Class<T> clazz, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("DELETE", url, headers, null, null, clazz, null, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    public <T> Mono<T> cachedDelete(String url, Map<String,String> headers,
                                    TypeReference<T> typeRef, Duration ttl, int maxRetries, int backoffMillis, int timeoutSeconds) {
        return cachedRequest("DELETE", url, headers, null, null, null, typeRef, ttl,
                Duration.ofSeconds(timeoutSeconds),
                buildRetry(maxRetries, backoffMillis));
    }

    // ================== Cached Requests sin parsear ==================

    /**
     * GET cached que retorna String (sin parsear)
     */
    public Mono<String> cachedGetAsString(String url, @Nullable Map<String, String> headers,
                                          @Nullable Map<String, String> queryParams,
                                          Duration ttl) {
        return cachedRequest("GET", url, headers, queryParams, null,
                String.class, null, ttl, defaultTimeout, defaultRetry);
    }

    /**
     * GET cached que retorna byte[]
     */
    public Mono<byte[]> cachedGetAsBytes(String url, @Nullable Map<String, String> headers,
                                         @Nullable Map<String, String> queryParams,
                                         Duration ttl) {
        return cachedRequest("GET", url, headers, queryParams, null,
                byte[].class, null, ttl, defaultTimeout, defaultRetry);
    }

    // ================== Internal cachedRequest ==================
    @SuppressWarnings("unchecked")
    private <T> Mono<T> cachedRequest(String method, String url, @Nullable Map<String,String> headers,
                                      @Nullable Map<String,String> queryParams, @Nullable Object body,
                                      @Nullable Class<T> clazz, @Nullable TypeReference<T> typeRef,
                                      Duration ttl, Duration timeout, Retry retry) {
        String key = buildCacheKey(method, url, headers, queryParams, body);

        // Check TTL cache
        if (enableTtlCache) {
            Optional<String> hit = ttlCache.get(key);
            if (hit.isPresent()) {
                return parseCachedJson(hit.get(), clazz, typeRef)
                        .doOnSuccess(v -> log.debug("TTL cache hit for key: {}", key));
            }
        }

        // Check LRU cache
        if (enableLruCache) {
            synchronized (lruCache) {
                String val = lruCache.get(key);
                if (val != null) {
                    log.debug("LRU cache hit for key: {}", key);
                    return parseCachedJson(val, clazz, typeRef);
                }
            }
        }

        // Check Caffeine cache
        if (enableCaffeineCache) {
            String val = caffeineCache.getIfPresent(key);
            if (val != null) {
                log.debug("Caffeine cache hit for key: {}", key);
                return parseCachedJson(val, clazz, typeRef);
            }
        }

        log.debug("Cache miss for key: {}", key);
        return exchangeGeneric(url, HttpMethod.valueOf(method), headers, queryParams, body,
                clazz, typeRef, timeout, retry)
                .doOnNext(v -> {
                    String json = serializeForCache(v);
                    if (enableTtlCache) ttlCache.put(key, json, ttl);
                    if (enableLruCache) {
                        synchronized (lruCache) {
                            lruCache.put(key, json);
                        }
                    }
                    if (enableCaffeineCache) caffeineCache.put(key, json);
                    log.debug("Stored in cache: {}", key);
                })
                .doOnError(e -> {
                    if (!(e instanceof RemoteFetchException)) {
                        log.error("Error in cached request {} {}: {}", method, url, e.getMessage());
                    }
                });
    }

    // ================== Exchange genérico ==================
    private <T> Mono<T> exchangeGeneric(String url, HttpMethod method,
                                        @Nullable Map<String,String> headers,
                                        @Nullable Map<String,String> queryParams,
                                        @Nullable Object body,
                                        @Nullable Class<T> clazz,
                                        @Nullable TypeReference<T> typeRef,
                                        Duration timeout,
                                        Retry retry) {
        return exchangeRaw(url, method, headers, queryParams, body, timeout, retry)
                .flatMap(resp -> resp.bodyToMono(String.class))
                .flatMap(json -> {
                    if (clazz != null) return parseJsonToClass(json, clazz);
                    if (typeRef != null) return parseJsonToTypeRef(json, typeRef);
                    return Mono.empty();
                })
                .doOnError(e -> {
                    if (!(e instanceof RemoteFetchException)) {
                        log.error("Error in exchangeGeneric {} {}: {}", method, url, e.getMessage());
                    }
                });
    }

    // ================== Helpers ==================
    private WebClient clientFor(String url) {
        return url.startsWith("lb://") ? lbClient : normalClient;
    }

    private static String normalizeMap(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "-";

        List<String> keys = new ArrayList<>(map.keySet());
        Collections.sort(keys);

        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < keys.size(); i++) {
            String k = keys.get(i);
            String v = map.get(k);

            sb.append(k).append('=').append(v);

            if (i < keys.size() - 1) {
                sb.append('&');
            }
        }

        return sb.toString();
    }

    private static String normalizeBody(@Nullable Object body) {
        if (body == null) return "-";
        if (body instanceof String) return "str:" + body.hashCode();
        if (body instanceof Map) return "map:" + body.hashCode();
        return "obj:" + body.hashCode();
    }

    private static String buildCacheKey(
            String method,
            String url,
            @Nullable Map<String,String> headers,
            @Nullable Map<String,String> queryParams,
            @Nullable Object body) {

        return new StringBuilder()
                .append(method).append("::")
                .append(url).append("::")
                .append(normalizeMap(headers)).append("::")
                .append(normalizeMap(queryParams)).append("::")
                .append(normalizeBody(body))
                .toString();
    }

    /**
     * Convierte un Map<String, String> en un string con formato
     * application/x-www-form-urlencoded.
     *
     * Ejemplo de salida: "key1=value1&key2=value2"
     *
     * @param data Mapa con pares clave/valor. Si es null o vacío, devuelve una cadena vacía.
     * @return Cadena con formato form-url-encoded.
     */
    public static String mapToFormUrlEncoded(Map<String, String> data) {
        if (data == null || data.isEmpty()) {
            return "";
        }

        return data.entrySet()
                .stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)
                        + "=" +
                        URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private Mono<WebClient.ResponseSpec> exchangeRaw(String url, HttpMethod method,
                                                     @Nullable Map<String, String> headers,
                                                     @Nullable Map<String, String> queryParams,
                                                     @Nullable Object body,
                                                     Duration timeout, Retry retry) {

        WebClient client = clientFor(url);

        boolean isAbsolute =
                url.startsWith("http://") ||
                        url.startsWith("https://") ||
                        url.startsWith("lb://");

        WebClient.RequestBodySpec req;

        if (isAbsolute) {
            String finalUrl = url;

            if (queryParams != null && !queryParams.isEmpty()) {
                StringBuilder sb = new StringBuilder(url);
                sb.append(url.contains("?") ? "&" : "?");

                queryParams.forEach((k, v) ->
                        sb.append(k).append("=").append(v).append("&")
                );

                sb.setLength(sb.length() - 1);
                finalUrl = sb.toString();
            }

            req = client.method(method).uri(finalUrl);

        } else {
            req = client.method(method).uri(uriBuilder -> {
                if (queryParams != null) {
                    queryParams.forEach(uriBuilder::queryParam);
                }
                return uriBuilder.path(url).build();
            });
        }

        // Headers
        if (headers != null) {
            req.headers(h -> headers.forEach(h::add));
        }

        WebClient.RequestHeadersSpec<?> finalReq;

        if (body == null) {
            finalReq = req;
        }
        else if (body instanceof String sBody) {
            // Detectar si el body es a=b&c=d
            boolean isFormUrl = FORM_URLENCODED_PATTERN.matcher(sBody).matches();

            // Detectar si usuario envió Content-Type específico
            boolean userSpecifiedContentType = headers != null &&
                    headers.keySet()
                            .stream()
                            .anyMatch(h -> h.equalsIgnoreCase("Content-Type"));

            if (!userSpecifiedContentType && isFormUrl) {
                req = req.contentType(MediaType.APPLICATION_FORM_URLENCODED);
            }

            finalReq = req.body(BodyInserters.fromValue(sBody));
        }
        else if (body instanceof Map<?,?> mapBody) {
            boolean hasFile = mapBody.values().stream().anyMatch(v ->
                    (v instanceof Resource) ||
                            (v instanceof byte[]) ||
                            (v instanceof File) ||
                            (v instanceof FileSystemResource)
            );

            // === Caso multipart (Map con archivos) ===
            if (hasFile) {
                MultipartBodyBuilder mb = new MultipartBodyBuilder();
                mapBody.forEach((k, v) -> {
                    if (v instanceof Resource r) mb.part(k.toString(), r);
                    else if (v instanceof byte[] bytes) mb.part(k.toString(), bytes);
                    else if (v instanceof File f) mb.part(k.toString(), new FileSystemResource(f));
                    else if (v instanceof FileSystemResource fsr) mb.part(k.toString(), fsr);
                    else mb.part(k.toString(), v != null ? v.toString() : "");
                });
                req = req.contentType(MediaType.MULTIPART_FORM_DATA);
                finalReq = req.body(BodyInserters.fromMultipartData(mb.build()));
            }
            // === Caso Map normal => JSON ===
            else {
                req = req.contentType(MediaType.APPLICATION_JSON);
                finalReq = req.body(BodyInserters.fromValue(mapBody));
            }
        }
        else {
            req = req.contentType(MediaType.APPLICATION_JSON);
            finalReq = req.body(BodyInserters.fromValue(body));
        }

        // ============================================================
        //               RESPONSE + MANEJO DE ERRORES
        // ============================================================

        return Mono.fromCallable(() -> finalReq.retrieve())
                .flatMap(responseSpec ->
                        responseSpec.onStatus(HttpStatusCode::isError, response ->
                                        response.bodyToMono(String.class)
                                                .defaultIfEmpty("")
                                                .flatMap(errorBody -> {
                                                    String errorMsg = String.format("Remote fetch failed with status %s: %s",
                                                            response.statusCode(), errorBody);
                                                    log.error(errorMsg);
                                                    return Mono.error(new RemoteFetchException(response.statusCode(), errorBody));
                                                })
                                )
                                .toBodilessEntity()
                                .map(entity -> responseSpec)
                )
                .retryWhen(retry != null ? retry : Retry.max(0))
                .timeout(timeout)
                .doOnError(e -> {
                    if (e instanceof TimeoutException) {
                        log.error("Timeout in {} request to {} after {}: {}",
                                method, url, timeout, e.getMessage());
                    } else if (!(e instanceof RemoteFetchException)) {
                        // Solo loguear si no es RemoteFetchException (ya fue logueado arriba)
                        log.error("Error in {} request to {}: {}", method, url, e.getMessage());
                    }
                });
    }

    // ================== Serialización y parsing ==================
    private String serializeForCache(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("Failed to serialize object for cache: {}", e.getMessage());
            return value.toString();
        }
    }

    private <T> Mono<T> parseCachedJson(String json, @Nullable Class<T> clazz, @Nullable TypeReference<T> typeRef) {
        return Mono.fromCallable(() -> {
                    if (clazz != null) {
                        return mapper.readValue(json, clazz);
                    } else if (typeRef != null) {
                        return mapper.readValue(json, typeRef);
                    }
                    throw new IllegalArgumentException("Either clazz or typeRef must be provided");
                })
                .subscribeOn(Schedulers.boundedElastic())
                .doOnError(e -> log.error("Error parsing cached JSON: {}", e.getMessage()));
    }

    private <T> Mono<T> parseJsonToClass(String json, Class<T> clazz) {
        return Mono.fromCallable(() -> mapper.readValue(json, clazz))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnError(e -> log.error("Error parsing json -> class {}: {}", clazz, e.getMessage()));
    }

    private <T> Mono<T> parseJsonToTypeRef(String json, TypeReference<T> typeRef) {
        return Mono.fromCallable(() -> mapper.readValue(json, typeRef))
                .subscribeOn(Schedulers.boundedElastic())
                .doOnError(e -> log.error("Error parsing json -> typeRef {}: {}", typeRef, e.getMessage()));
    }

    // ================== Cache Management ==================

    /**
     * Limpia completamente el cache TTL.
     *
     * @example
     * fetcher.clearTtlCache();
     */
    public void clearTtlCache() {
        ttlCache.clear();
        log.info("TTL cache cleared");
    }

    /**
     * Limpia completamente el cache LRU.
     *
     * @example
     * fetcher.clearLruCache();
     */
    public void clearLruCache() {
        synchronized (lruCache) {
            lruCache.clear();
        }
        log.info("LRU cache cleared");
    }

    /**
     * Limpia completamente el cache Caffeine.
     *
     * @example
     * fetcher.clearCaffeineCache();
     */
    public void clearCaffeineCache() {
        caffeineCache.invalidateAll();
        log.info("Caffeine cache cleared");
    }

    /**
     * Limpia todos los caches habilitados (TTL, LRU y Caffeine).
     *
     * @example
     * fetcher.resetCache();
     */
    public void resetCache() {
        if (enableTtlCache) clearTtlCache();
        if (enableLruCache) clearLruCache();
        if (enableCaffeineCache) clearCaffeineCache();
        log.info("All caches cleared");
    }

    /**
     * Obtiene estadísticas de uso de cache.
     *
     * @return Map con estadísticas
     */
    public Map<String, Object> getCacheStats() {
        Map<String, Object> stats = new HashMap<>();

        if (enableTtlCache) {
            // SimpleTtlCache no tiene estadísticas incorporadas
            stats.put("ttlCacheEnabled", true);
        }

        if (enableLruCache) {
            synchronized (lruCache) {
                stats.put("lruCacheSize", lruCache.size());
                stats.put("lruCacheEnabled", true);
            }
        }

        if (enableCaffeineCache) {
            stats.put("caffeineCacheStats", caffeineCache.stats().toString());
            stats.put("caffeineCacheEnabled", true);
        }

        return stats;
    }

    // ================== Exception class ==================
    public static class RemoteFetchException extends RuntimeException {
        private final HttpStatusCode statusCode;
        private final String responseBody;

        public RemoteFetchException(HttpStatusCode statusCode, String body) {
            super("Remote fetch failed with status " + statusCode + ": " + body);
            this.statusCode = statusCode;
            this.responseBody = body;
        }

        public HttpStatusCode getStatusCode() {
            return statusCode;
        }

        public String getResponseBody() {
            return responseBody;
        }
    }

}