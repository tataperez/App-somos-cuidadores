package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class WorkerEmailRequiredException extends BusinessRuleException {

    public WorkerEmailRequiredException() {
        super("email-obligatorio", "Para dar acceso a la aplicación, el trabajador necesita un correo electrónico.");
    }
}
