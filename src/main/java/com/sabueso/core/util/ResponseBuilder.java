package com.sabueso.core.util;

import com.sabueso.core.dto.BaseObjectDTO;
import org.springframework.http.server.reactive.ServerHttpRequest;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Builder centralizado para generar respuestas estándar tipo {@link BaseObjectDTO}
 * en entornos WebFlux (Reactor).
 *
 * Proporciona métodos para respuestas exitosas y errores,
 * permitiendo incluir información del request como endpoint y headers.
 */
public final class ResponseBuilder {

    private ResponseBuilder() {
        // Utility class
    }

    /**
     * Crea una respuesta estándar con datos, mensaje y metadatos del request.
     *
     * @param request       Petición actual (ServerHttpRequest en WebFlux).
     * @param dataRequest   Datos recibidos en la petición original.
     * @param data          Datos que se regresarán en la respuesta.
     * @param statusCodeStr Código HTTP en formato texto (ej. "200", "500").
     * @param message       Mensaje informativo o descriptivo.
     * @return Mono envolviendo un {@link BaseObjectDTO}.
     * @param <T> Tipo del objeto contenido en data.
     */
    public static <T> Mono<BaseObjectDTO<T>> create(
            ServerHttpRequest request,
            T dataRequest,
            T data,
            String statusCodeStr,
            String message
    ) {

        Integer statusCode = parseStatus(statusCodeStr);

        BaseObjectDTO<T> response = BaseObjectDTO.<T>builder()
                .traceId(UUID.randomUUID().toString())
                .code(getCodeByStatus(statusCode))
                .message(message)
                .date(LocalDateTime.now())
                .status(statusCode)
                .data(data)
                .endpoint(HttpRequestUtils.getFullEndpoint(request))
                .headers(HttpRequestUtils.getRequestInfoAsJson(request))
                .dataRequest(dataRequest)
                .build();

        return Mono.just(response);
    }

    public static <T> Mono<BaseObjectDTO<T>> error(
            ServerHttpRequest request,
            String status,
            String message
    ) {
        return create(request, null, null, status, message);
    }

    /**
     * Genera una respuesta de error basada en una excepción.
     *
     * @param e Excepción capturada.
     * @return Mono con {@link BaseObjectDTO}.
     * @param <T> Tipo esperado del data (normalmente null).
     */
    public static <T> Mono<BaseObjectDTO<T>> error(ServerHttpRequest request, Throwable e) {
        String msg = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
        return error(request, "500", msg);
    }

    /**
     * Genera una respuesta de error con un código y mensaje personalizado.
     *
     * @param status Código HTTP.
     * @param message Mensaje de error.
     */
    public static <T> Mono<BaseObjectDTO<T>> error(String status, String message) {
        Integer statusCode = parseStatus(status);

        BaseObjectDTO<T> response = BaseObjectDTO.<T>builder()
                .traceId(UUID.randomUUID().toString())
                .code(getCodeByStatus(statusCode))
                .message(message)
                .date(LocalDateTime.now())
                .status(statusCode)
                .data(null)
                .build();

        return Mono.just(response);
    }

    /**
     * Convierte una cadena a entero.
     * Regresa 500 en caso de error.
     */
    private static int parseStatus(String code) {
        try {
            return Integer.parseInt(code);
        } catch (NumberFormatException e) {
            return 500;
        }
    }

    /**
     * Dependiendo del código HTTP regresa una cadena del tipo:
     * <ul>
     *     <li>"SUCCESS" → 200–299</li>
     *     <li>"INFO"    → 100–199</li>
     *     <li>"ERROR"   → 300+ o inválidos</li>
     * </ul>
     */
    private static String getCodeByStatus(Integer code) {
        try {
            if (code == null) return "ERROR";

            if (code >= 100 && code <= 199) return "INFO";
            if (code >= 200 && code <= 299) return "SUCCESS";

            return "ERROR";

        } catch (Exception e) {
            return "ERROR";
        }
    }

}
