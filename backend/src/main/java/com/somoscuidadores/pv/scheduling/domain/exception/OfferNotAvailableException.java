package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class OfferNotAvailableException extends ConflictException {

    public OfferNotAvailableException() {
        super("oferta-no-disponible", "Este servicio acaba de ser asignado a otro trabajador (o la oficina lo ha retirado).");
    }
}
