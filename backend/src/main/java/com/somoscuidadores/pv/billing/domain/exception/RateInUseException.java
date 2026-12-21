package com.somoscuidadores.pv.billing.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

/** La tarifa ya se aplicó a servicios realizados: sus precios no se cambian hacia atrás. */
public class RateInUseException extends BusinessRuleException {

    public RateInUseException(String message) {
        super("tarifa-en-uso", message);
    }
}
