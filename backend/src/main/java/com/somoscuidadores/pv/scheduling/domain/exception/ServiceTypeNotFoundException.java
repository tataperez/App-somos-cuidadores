package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class ServiceTypeNotFoundException extends NotFoundException {

    public ServiceTypeNotFoundException() {
        super("tipo-servicio-no-encontrado", "El tipo de servicio no existe o está desactivado.");
    }
}
