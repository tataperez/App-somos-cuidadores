package com.somoscuidadores.pv.identity.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class LastAdministratorException extends BusinessRuleException {

    public LastAdministratorException() {
        super("ultimo-administrador", "Debe quedar al menos un administrador activo.");
    }
}
