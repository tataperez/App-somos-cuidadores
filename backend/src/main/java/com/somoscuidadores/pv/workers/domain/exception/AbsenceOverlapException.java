package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class AbsenceOverlapException extends ConflictException {

    public AbsenceOverlapException() {
        super("ausencia-solapada", "Ya hay una ausencia solicitada o aprobada que coincide con esas fechas.");
    }
}
