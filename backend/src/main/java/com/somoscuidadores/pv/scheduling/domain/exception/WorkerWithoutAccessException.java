package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class WorkerWithoutAccessException extends BusinessRuleException {

    public WorkerWithoutAccessException() {
        super("trabajador-sin-acceso", "Para proponerle un servicio, el trabajador necesita acceso a la aplicación.");
    }
}
