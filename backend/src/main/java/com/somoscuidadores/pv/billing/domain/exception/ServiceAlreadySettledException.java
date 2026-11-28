package com.somoscuidadores.pv.billing.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class ServiceAlreadySettledException extends ConflictException {

    public ServiceAlreadySettledException() {
        super("servicio-ya-liquidado",
            "Alguno de los servicios acaba de incluirse en otra liquidación. Vuelve a intentarlo.");
    }
}
