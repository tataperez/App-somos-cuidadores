package com.somoscuidadores.pv.billing.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class RateNotFoundException extends NotFoundException {

    public RateNotFoundException() {
        super("tarifa-no-encontrada", "La tarifa no existe.");
    }
}
