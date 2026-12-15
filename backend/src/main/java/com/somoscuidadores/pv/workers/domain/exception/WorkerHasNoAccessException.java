package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class WorkerHasNoAccessException extends ConflictException {

    public WorkerHasNoAccessException() {
        super("sin-acceso", "Este trabajador todavía no tiene acceso a la aplicación: dale acceso primero.");
    }
}
