package com.somoscuidadores.pv.shared.domain.exception;

/** La operación credenciales o sesión no válidas (401). */
public class AuthenticationFailedException extends DomainException {

    public AuthenticationFailedException(String code, String message) {
        super(code, message);
    }
}
