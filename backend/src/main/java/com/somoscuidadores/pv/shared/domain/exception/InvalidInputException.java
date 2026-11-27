package com.somoscuidadores.pv.shared.domain.exception;

/** La operación datos de entrada no válidos para el dominio (400). */
public class InvalidInputException extends DomainException {

    public InvalidInputException(String code, String message) {
        super(code, message);
    }
}
