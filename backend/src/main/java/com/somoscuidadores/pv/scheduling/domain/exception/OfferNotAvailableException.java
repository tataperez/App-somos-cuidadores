package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class OfferNotAvailableException extends ConflictException {

    public OfferNotAvailableException() {
        super("oferta-no-disponible", "El servicio ya fue asignado a otra persona o ya no está disponible.");
    }
}
