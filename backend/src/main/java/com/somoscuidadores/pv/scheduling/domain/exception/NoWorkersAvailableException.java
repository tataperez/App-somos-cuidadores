package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class NoWorkersAvailableException extends BusinessRuleException {

    public NoWorkersAvailableException() {
        super("sin-trabajadores-disponibles",
            "No hay trabajadores disponibles para ese horario (con acceso a la app y sin otro servicio, ausencia o "
                + "falta de tiempo para el desplazamiento).");
    }
}
