package com.sabueso.core.util;

import org.springframework.http.server.reactive.ServerHttpRequest;

import java.util.HashMap;
import java.util.Map;

/**
 * Utilidades para extraer información de un ServerHttpRequest
 * en entornos WebFlux, incluyendo endpoint completo, headers y metadata.
 *
 * Toda la serialización JSON se realiza a través de la clase {@link Mapper}.
 */
public final class HttpRequestUtils {

    private HttpRequestUtils() {
        // Utility class
    }

    /**
     * Obtiene el endpoint completo de la petición:
     * URL base + query params si existen.
     *
     * @param request ServerHttpRequest actual.
     * @return URL completa como String.
     */
    public static String getFullEndpoint(ServerHttpRequest request) {
        return request.getURI().toString();
    }

    /**
     * Obtiene todos los headers en un Map<String,String>.
     *
     * @param request ServerHttpRequest actual.
     * @return Mapa con headers.
     */
    public static Map<String, String> getHeaders(ServerHttpRequest request) {
        Map<String, String> headers = new HashMap<>();

        request.getHeaders().forEach((name, values) -> {
            headers.put(name, String.join(",", values));
        });

        return headers;
    }

    /**
     * Devuelve los headers en formato JSON usando {@link Mapper#toJson(Object)}.
     *
     * @param request ServerHttpRequest actual.
     * @return Cadena JSON representando los headers.
     */
    public static String getHeadersAsJson(ServerHttpRequest request) {
        return Mapper.toPrettyJson(getHeaders(request));
    }

    /**
     * Obtiene información extendida del request:
     * método, uri, endpoint completo, ip, protocolo, content-type y headers.
     *
     * @param request ServerHttpRequest actual.
     * @return Mapa con metadatos de la petición.
     */
    public static Map<String, Object> getRequestInfo(ServerHttpRequest request) {
        Map<String, Object> info = new HashMap<>();

        info.put("method", request.getMethod() != null ? request.getMethod().name() : null);
        info.put("uri", request.getURI().getPath());
        info.put("fullUrl", getFullEndpoint(request));
        info.put("ip", request.getRemoteAddress() != null ? request.getRemoteAddress().getAddress().getHostAddress() : null);
        info.put("protocol", request.getURI().getScheme());
        info.put("contentType", request.getHeaders().getContentType() != null ? request.getHeaders().getContentType().toString() : null);
        info.put("headers", getHeaders(request));

        return info;
    }

    /**
     * Retorna la información extendida del request en formato JSON.
     *
     * @param request ServerHttpRequest actual.
     * @return JSON como String.
     */
    public static String getRequestInfoAsJson(ServerHttpRequest request) {
        return Mapper.toPrettyJson(getRequestInfo(request));
    }

    /**
     * Igual que getRequestInfoAsJson, pero formateado (pretty print).
     *
     * @param request ServerHttpRequest actual.
     * @return JSON formateado como String.
     */
    public static String getRequestInfoAsPrettyJson(ServerHttpRequest request) {
        return Mapper.toPrettyJson(getRequestInfo(request));
    }
}
