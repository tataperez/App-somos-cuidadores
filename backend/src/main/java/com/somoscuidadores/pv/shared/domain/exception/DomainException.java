package com.somoscuidadores.pv.shared.domain.exception;

/**
 * Error de negocio expresado en el dominio, sin dependencias de frameworks.
 * {@code code} es un identificador estable (kebab-case) que la API expone como parte del
 * {@code type} del Problem Details; el mensaje se muestra al usuario, así que no debe contener datos internos.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;
    private final transient java.util.Map<String, Object> details;

    protected DomainException(String code, String message) {
        this(code, message, java.util.Map.of());
    }

    /** @param details datos adicionales para el cliente (p. ej. la lista de conflictos); sin datos sensibles. */
    protected DomainException(String code, String message, java.util.Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = java.util.Map.copyOf(details);
    }

    public String code() {
        return code;
    }

    public java.util.Map<String, Object> details() {
        return details;
    }
}
