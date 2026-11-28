package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class ServiceNotFoundException extends NotFoundException {

    public ServiceNotFoundException() {
        super("servicio-no-encontrado", "El servicio no existe.");
    }
}
