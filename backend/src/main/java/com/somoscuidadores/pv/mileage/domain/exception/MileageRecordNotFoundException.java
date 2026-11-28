package com.somoscuidadores.pv.mileage.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class MileageRecordNotFoundException extends NotFoundException {

    public MileageRecordNotFoundException() {
        super("km-no-encontrados", "El registro de kilómetros no existe.");
    }
}
