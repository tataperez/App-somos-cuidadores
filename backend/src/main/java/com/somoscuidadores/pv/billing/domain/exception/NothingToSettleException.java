package com.somoscuidadores.pv.billing.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class NothingToSettleException extends BusinessRuleException {

    public NothingToSettleException() {
        super("sin-servicios", "No hay servicios realizados sin liquidar en ese periodo.");
    }
}
