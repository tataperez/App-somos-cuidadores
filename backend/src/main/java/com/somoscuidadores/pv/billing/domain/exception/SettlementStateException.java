package com.somoscuidadores.pv.billing.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class SettlementStateException extends BusinessRuleException {

    public SettlementStateException(String message) {
        super("liquidacion-estado", message);
    }
}
