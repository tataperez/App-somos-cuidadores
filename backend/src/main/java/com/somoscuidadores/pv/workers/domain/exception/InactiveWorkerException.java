package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class InactiveWorkerException extends BusinessRuleException {

    public InactiveWorkerException() {
        super("trabajador-inactivo", "El trabajador está dado de baja.");
    }
}
