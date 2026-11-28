package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class ServiceStateException extends BusinessRuleException {

    public ServiceStateException() {
        super("estado-no-permite", "El servicio no admite esta operación en su estado actual.");
    }
}
