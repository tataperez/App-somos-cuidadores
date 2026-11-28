package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

/** Fichaje u horas reales que incumplen una regla (422), con un mensaje concreto para el usuario. */
public class ExecutionRuleException extends BusinessRuleException {

    public ExecutionRuleException(String code, String message) {
        super(code, message);
    }
}
