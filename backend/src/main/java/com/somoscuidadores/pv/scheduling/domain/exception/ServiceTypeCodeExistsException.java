package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class ServiceTypeCodeExistsException extends ConflictException {

    public ServiceTypeCodeExistsException() {
        super("tipo-servicio-duplicado", "Ya existe un tipo de servicio con ese código.");
    }
}
