package com.somoscuidadores.pv.identity.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.AuthenticationFailedException;

public class InvalidSessionException extends AuthenticationFailedException {

    public InvalidSessionException() {
        super("sesion-invalida", "Tu sesión ha caducado. Vuelve a iniciar sesión.");
    }
}
