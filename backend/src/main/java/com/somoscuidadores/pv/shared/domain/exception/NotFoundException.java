package com.somoscuidadores.pv.shared.domain.exception;

/** La operación no existe o no está a tu alcance (404). */
public class NotFoundException extends DomainException {

    public NotFoundException(String code, String message) {
        super(code, message);
    }
}
