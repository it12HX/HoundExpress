package com.sabueso.core.fetcher;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Cache simple basado en TTL (Time-To-Live) para almacenar valores con expiración automática.
 *
 * @param <V> Tipo de valor a almacenar
 *
 * @example
 * <pre>{@code
 * SimpleTtlCache<String> cache = new SimpleTtlCache<>();
 * cache.put("key1", "valor1", Duration.ofMinutes(5));
 * Optional<String> val = cache.get("key1");
 * }</pre>
 */
public class SimpleTtlCache<V> {

    private final ConcurrentMap<String, CacheEntry<V>> store = new ConcurrentHashMap<>();

    /**
     * Almacena un valor en el cache con un TTL específico.
     * @param key Clave del cache
     * @param value Valor a almacenar
     * @param ttl Tiempo de vida del valor
     */
    public void put(String key, V value, Duration ttl) {
        store.put(key, new CacheEntry<>(value, System.currentTimeMillis() + ttl.toMillis()));
    }

    /**
     * Recupera un valor del cache si no ha expirado.
     * @param key Clave del cache
     * @return Optional con el valor si existe y no ha expirado
     */
    public Optional<V> get(String key) {
        CacheEntry<V> e = store.get(key);
        if (e == null) return Optional.empty();
        if (System.currentTimeMillis() > e.expiry) {
            store.remove(key);
            return Optional.empty();
        }
        return Optional.of(e.value);
    }

    /**
     * Limpia todo el cache.
     *
     * @example
     * <pre>{@code
     * cache.clear();
     * }</pre>
     */
    public void clear() {
        store.clear();
    }

    // Clase interna que almacena el valor y la fecha de expiración
    private static class CacheEntry<V> {
        final V value;
        final long expiry;
        CacheEntry(V value, long expiry) {
            this.value = value;
            this.expiry = expiry;
        }
    }
}
