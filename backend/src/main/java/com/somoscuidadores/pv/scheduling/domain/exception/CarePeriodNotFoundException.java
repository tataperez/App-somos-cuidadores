package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class CarePeriodNotFoundException extends NotFoundException {

    public CarePeriodNotFoundException() {
        super("periodo-no-encontrado", "El periodo de asistencia no existe.");
    }
}
