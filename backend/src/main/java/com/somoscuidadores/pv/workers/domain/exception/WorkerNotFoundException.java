package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class WorkerNotFoundException extends NotFoundException {

    public WorkerNotFoundException() {
        super("trabajador-no-encontrado", "El trabajador no existe.");
    }
}
