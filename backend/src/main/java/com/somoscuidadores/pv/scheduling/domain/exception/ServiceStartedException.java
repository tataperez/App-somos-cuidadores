package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;

public class ServiceStartedException extends BusinessRuleException {

    public ServiceStartedException() {
        super("servicio-iniciado",
            "El servicio ya tiene horas reales registradas: no se puede reprogramar, desasignar ni cancelar.");
    }
}
