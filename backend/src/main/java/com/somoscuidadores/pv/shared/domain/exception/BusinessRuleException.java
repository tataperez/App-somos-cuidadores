package com.somoscuidadores.pv.shared.domain.exception;

/** La operación incumple una regla de negocio (422). */
public class BusinessRuleException extends DomainException {

    public BusinessRuleException(String code, String message) {
        super(code, message);
    }
}
