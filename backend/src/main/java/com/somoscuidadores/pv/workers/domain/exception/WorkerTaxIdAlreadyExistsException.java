package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class WorkerTaxIdAlreadyExistsException extends ConflictException {

    public WorkerTaxIdAlreadyExistsException() {
        super("nif-duplicado", "Ya existe un trabajador con esa identificación.");
    }
}
