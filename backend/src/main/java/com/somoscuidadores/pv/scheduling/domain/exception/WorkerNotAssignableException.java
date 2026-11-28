package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class WorkerNotAssignableException extends BusinessRuleException {

    public WorkerNotAssignableException() {
        super("trabajador-no-disponible", "El trabajador está dado de baja.");
    }
}
