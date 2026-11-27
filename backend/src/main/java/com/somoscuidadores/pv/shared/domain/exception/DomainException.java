package com.somoscuidadores.pv.shared.domain.exception;

/**
 * Error de negocio expresado en el dominio, sin dependencias de frameworks.
 * {@code code} es un identificador estable (kebab-case) que la API expone como parte del
 * {@code type} del Problem Details; el mensaje se muestra al usuario, así que no debe contener datos internos.
 */
public abstract class DomainException extends RuntimeException {

    private final String code;

    protected DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
