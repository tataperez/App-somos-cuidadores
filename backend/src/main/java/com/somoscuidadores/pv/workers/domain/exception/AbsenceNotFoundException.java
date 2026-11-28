package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class AbsenceNotFoundException extends NotFoundException {

    public AbsenceNotFoundException() {
        super("ausencia-no-encontrada", "La ausencia no existe.");
    }
}
