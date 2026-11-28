package com.somoscuidadores.pv.billing.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class RateOverlapException extends ConflictException {

    public RateOverlapException() {
        super("tarifa-solapada", "Ya hay una tarifa con el mismo ámbito vigente en esas fechas. "
            + "Pon fecha final a la anterior o ajusta las fechas.");
    }
}
