package com.somoscuidadores.pv.shared.domain.exception;

/** La operación entra en conflicto con el estado actual, p. ej. duplicado (409). */
public class ConflictException extends DomainException {

    public ConflictException(String code, String message) {
        super(code, message);
    }
}
