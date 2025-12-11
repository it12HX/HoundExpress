package com.sabueso.core.exception;

import com.sabueso.core.audit.AuditService;
import com.sabueso.core.dto.BaseObjectDTO;
import com.sabueso.core.util.ResponseBuilder;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
@Order(-100)
public class CustomExceptionHandler {

    private final AuditService auditService;
    private final MessageSource messageSource; // 🔵 IMPORTANTE: fuerza los mensajes en inglés

    /**
     * Handles @Valid validation errors in request bodies.
     */
    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<BaseObjectDTO<Object>>> handleWebExchangeBindException(
            WebExchangeBindException ex,
            ServerHttpRequest request
    ) {
        log.info("🔵 Handler caught WebExchangeBindException");

        List<String> errors = ex.getFieldErrors().stream()
                .map(f -> f.getField() + ": " + messageSource.getMessage(f, Locale.ENGLISH))
                .collect(Collectors.toList());

        String message = "Validation error: " + String.join(", ", errors);

        return ResponseBuilder.error(request, "400", message)
                .flatMap(resp -> auditService.saveAudit(resp)
                        .thenReturn(ResponseEntity.status(HttpStatus.BAD_REQUEST).body(resp))
                );
    }

    /**
     * Handles validation errors for parameters (@RequestParam, @PathVariable).
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public Mono<ResponseEntity<BaseObjectDTO<Object>>> handleConstraintViolation(
            ConstraintViolationException ex,
            ServerHttpRequest request
    ) {
        log.info("🔵 Handler caught ConstraintViolationException");

        String errors = ex.getConstraintViolations().stream()
                .map(violation ->
                        messageSource.getMessage(
                                violation.getMessageTemplate(),   // e.g. {javax.validation.constraints.NotNull.message}
                                null,
                                violation.getMessage(),           // fallback
                                Locale.ENGLISH
                        )
                )
                .collect(Collectors.joining(", "));

        String message = "Restrictions violation: " + errors;

        return ResponseBuilder.error(request, "400", message)
                .flatMap(resp -> auditService.saveAudit(resp)
                        .thenReturn(ResponseEntity.status(HttpStatus.BAD_REQUEST).body(resp))
                );
    }

    /**
     * Handles ServerWebInputException (when WebFlux wraps validation errors).
     */
    @ExceptionHandler(ServerWebInputException.class)
    public Mono<ResponseEntity<BaseObjectDTO<Object>>> handleServerWebInputException(
            ServerWebInputException ex,
            ServerHttpRequest request
    ) {
        log.info("🔵 Handler caught ServerWebInputException");

        String message = "Invalid input data. Please verify the submitted parameters.";

        if (ex.getCause() instanceof WebExchangeBindException bindEx) {
            List<String> errors = bindEx.getFieldErrors().stream()
                    .map(f -> f.getField() + ": " + messageSource.getMessage(f, Locale.ENGLISH))
                    .collect(Collectors.toList());

            message = "Validation error: " + String.join(", ", errors);
        }

        return ResponseBuilder.error(request, "400", message)
                .flatMap(resp -> auditService.saveAudit(resp)
                        .thenReturn(ResponseEntity.status(HttpStatus.BAD_REQUEST).body(resp))
                );
    }

    /**
     * Handles business logic errors (IllegalArgumentException).
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public Mono<ResponseEntity<BaseObjectDTO<Object>>> handleIllegalArgument(
            IllegalArgumentException ex,
            ServerHttpRequest request
    ) {
        log.info("🔵 Handler caught IllegalArgumentException");

        // Si los mensajes personalizados son claves de MessageSource, se traducen.
        String message = messageSource.getMessage(
                ex.getMessage(), null, ex.getMessage(), Locale.ENGLISH
        );

        return ResponseBuilder.error(request, "400", message)
                .flatMap(resp -> auditService.saveAudit(resp)
                        .thenReturn(ResponseEntity.status(HttpStatus.BAD_REQUEST).body(resp))
                );
    }

    /**
     * Handles custom application exceptions.
     */
    @ExceptionHandler(CustomException.class)
    public Mono<ResponseEntity<BaseObjectDTO<Object>>> handleCustom(
            CustomException ex,
            ServerHttpRequest request
    ) {
        log.info("🔵 Handler caught CustomException");

        String message = messageSource.getMessage(
                ex.getMessage(), null, ex.getMessage(), Locale.ENGLISH
        );

        return ResponseBuilder.error(request, String.valueOf(ex.getStatus().value()), message)
                .flatMap(resp -> auditService.saveAudit(resp)
                        .thenReturn(ResponseEntity.status(ex.getStatus()).body(resp))
                );
    }

    /**
     * Catches any uncaught exceptions.
     */
    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<BaseObjectDTO<Object>>> handleGenericException(
            Exception ex,
            ServerHttpRequest request
    ) {
        log.error("🔴 Handler caught generic Exception: {}", ex.getClass().getName(), ex);

        String message = messageSource.getMessage(
                ex.getMessage(), null, ex.getMessage(), Locale.ENGLISH
        );

        return ResponseBuilder.error(request, "500", message)
                .flatMap(resp -> auditService.saveAudit(resp)
                        .thenReturn(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(resp))
                );
    }
}
