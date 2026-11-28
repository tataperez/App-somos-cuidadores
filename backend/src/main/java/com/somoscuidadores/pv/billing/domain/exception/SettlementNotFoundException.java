package com.somoscuidadores.pv.billing.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class SettlementNotFoundException extends NotFoundException {

    public SettlementNotFoundException() {
        super("liquidacion-no-encontrada", "La liquidación no existe.");
    }
}
