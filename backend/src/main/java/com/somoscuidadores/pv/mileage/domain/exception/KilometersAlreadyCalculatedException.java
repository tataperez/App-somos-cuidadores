package com.somoscuidadores.pv.mileage.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class KilometersAlreadyCalculatedException extends ConflictException {

    public KilometersAlreadyCalculatedException() {
        super("km-ya-calculados", "Los km ya se calcularon y no se pueden recalcular; para corregirlos, autoriza otros km.");
    }
}
