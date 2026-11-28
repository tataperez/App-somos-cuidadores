package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class QualificationNotFoundException extends NotFoundException {

    public QualificationNotFoundException() {
        super("habilitacion-no-encontrada", "La habilitación no existe.");
    }
}
