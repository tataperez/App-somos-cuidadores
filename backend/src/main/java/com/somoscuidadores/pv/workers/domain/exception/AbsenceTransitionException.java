package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class AbsenceTransitionException extends BusinessRuleException {

    public AbsenceTransitionException() {
        super("transicion-no-permitida", "La ausencia ya no se puede modificar en su estado actual.");
    }
}
