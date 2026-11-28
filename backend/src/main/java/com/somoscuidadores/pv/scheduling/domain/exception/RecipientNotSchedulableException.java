package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class RecipientNotSchedulableException extends BusinessRuleException {

    public RecipientNotSchedulableException() {
        super("persona-no-programable", "La persona atendida o su cliente están desactivados: no se le pueden programar servicios.");
    }
}
