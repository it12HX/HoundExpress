package com.sabueso.core.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Excepción personalizada de negocio con código HTTP asociado.
 *
 * Permite lanzar errores específicos de la aplicación
 * y que los handlers devuelvan el status correspondiente.
 */
@Getter
public class CustomException extends RuntimeException {

    /**
     * Código HTTP asociado al error.
     */
    private final HttpStatus status;

    /**
     * Constructor.
     *
     * @param message Mensaje descriptivo del error.
     * @param status Código HTTP que debe devolverse.
     */
    public CustomException(String message, HttpStatus status) {
        super(message);
        this.status = status;
    }
}
