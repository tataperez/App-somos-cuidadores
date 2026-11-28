package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class WorkerAlreadyHasAccessException extends ConflictException {

    public WorkerAlreadyHasAccessException() {
        super("acceso-ya-existe", "Este trabajador ya tiene acceso a la aplicación.");
    }
}
