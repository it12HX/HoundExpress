package com.sabueso.core.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Clase utilitaria para operaciones comunes de JSON utilizando Jackson.
 * Permite parsear cadenas JSON a objetos Java, convertir objetos entre tipos,
 * y serializar objetos a texto JSON. En caso de error, los métodos retornan null.
 *
 * <p><b>Ejemplos de uso:</b></p>
 *
 * <pre>{@code
 * // Ejemplo 1: Parsear JSON a una clase
 * String json = "{\"nombre\":\"John\", \"edad\":30}";
 * Persona persona = Mapper.parse(json, Persona.class);
 *
 * // Ejemplo 2: Parsear una lista desde JSON
 * String jsonList = "[{\"id\":1}, {\"id\":2}]";
 * List<Item> items = Mapper.parse(jsonList, new TypeReference<List<Item>>() {});
 *
 * // Ejemplo 3: Convertir un objeto a otra clase
 * UsuarioDTO dto = Mapper.convert(usuario, UsuarioDTO.class);
 *
 * // Ejemplo 4: Convertir objeto a JSON
 * String jsonOutput = Mapper.toJson(persona);
 * }</pre>
 */

public final class Mapper {

    private static final Logger LOG = Logger.getLogger(Mapper.class.getName());

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY, true)
            .configure(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE, false)
            .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
            .registerModule(new JavaTimeModule());



    private Mapper() {
        // utility class
    }

    /**
     * Parsea un texto JSON a una instancia de la clase especificada.
     * <p>
     * Devuelve {@code null} si el JSON es inválido o si ocurre un error durante la deserialización.
     *
     * @param json  JSON en formato String que se desea convertir.
     * @param clazz Clase destino a la cual se mapeará el JSON.
     * @param <T>   Tipo del objeto resultante.
     * @return Instancia de la clase T si se pudo parsear, o {@code null} en caso de error.
     */
    public static <T> T parse(String json, Class<T> clazz) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readValue(json, clazz);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Error parsing JSON to " + clazz.getName() + ": " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * Parsea un JSON utilizando un {@link TypeReference}, útil para listas,
     * mapas u objetos genéricos.
     * <p>
     * Devuelve {@code null} si el JSON es inválido o si ocurre un error.
     *
     * @param json    JSON que se desea convertir.
     * @param typeRef Referencia de tipo destino (generalmente para estructuras genéricas).
     * @param <T>     Tipo del objeto resultante.
     * @return Objeto del tipo T si la conversión fue exitosa, o {@code null} si falló.
     */
    public static <T> T parse(String json, TypeReference<T> typeRef) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readValue(json, typeRef);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Error parsing JSON to TypeReference: " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * Convierte un objeto a otra clase utilizando Jackson.
     * <p>
     * Devuelve {@code null} si ocurre un error, si el objeto no es convertible,
     * o si {@code from} es {@code null}.
     *
     * @param from    Objeto origen que se desea transformar.
     * @param toClass Clase destino.
     * @param <T>     Tipo del objeto resultante.
     * @return Instancia de T convertida, o {@code null} en caso de error.
     */
    public static <T> T convert(Object from, Class<T> toClass) {
        if (from == null) return null;
        try {
            return MAPPER.convertValue(from, toClass);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Error converting object to " + toClass.getName() + ": " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * Convierte un objeto Java a su representación JSON en formato String.
     * <p>
     * Devuelve {@code null} si ocurre un error durante la serialización
     * o si {@code value} es {@code null}.
     *
     * @param value Objeto que se desea serializar.
     * @return String JSON del objeto o {@code null} si falla.
     */
    public static String toJson(Object value) {
        if (value == null) return null;
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Error converting object to JSON: " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * Serializa un objeto a JSON con formato legible (pretty print).
     * Útil para logs y debugging.
     *
     * @param value Objeto a serializar.
     * @return JSON formateado o {@code null} si ocurre un error.
     */
    public static String toPrettyJson(Object value) {
        if (value == null) return null;
        try {
            return MAPPER.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(value);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Error converting object to pretty JSON: " + e.getMessage(), e);
            return null;
        }
    }

}
