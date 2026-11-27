package com.somoscuidadores.pv.identity.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.AuthenticationFailedException;

public class InvalidCredentialsException extends AuthenticationFailedException {

    public InvalidCredentialsException() {
        super("credenciales-invalidas", "Correo o contraseña incorrectos, o la cuenta está bloqueada temporalmente.");
    }
}
