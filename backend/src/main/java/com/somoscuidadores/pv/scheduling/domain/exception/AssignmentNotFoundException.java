package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class AssignmentNotFoundException extends NotFoundException {

    public AssignmentNotFoundException() {
        super("asignacion-no-encontrada", "La propuesta o asignación no existe.");
    }
}
