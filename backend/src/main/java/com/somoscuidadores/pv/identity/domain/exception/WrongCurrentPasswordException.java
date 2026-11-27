package com.somoscuidadores.pv.identity.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class WrongCurrentPasswordException extends BusinessRuleException {

    public WrongCurrentPasswordException() {
        super("contrasena-actual-incorrecta", "La contraseña actual no es correcta.");
    }
}
