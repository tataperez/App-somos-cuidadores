package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class OfferNotAvailableException extends ConflictException {

    public OfferNotAvailableException() {
        super("oferta-no-disponible", "Esta propuesta ya no está disponible (otra persona la aceptó o la oficina la retiró).");
    }
}
