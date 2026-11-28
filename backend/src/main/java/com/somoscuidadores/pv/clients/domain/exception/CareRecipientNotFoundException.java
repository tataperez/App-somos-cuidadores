package com.somoscuidadores.pv.clients.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class CareRecipientNotFoundException extends NotFoundException {

    public CareRecipientNotFoundException() {
        super("persona-atendida-no-encontrada", "La persona atendida no existe o no pertenece a este cliente.");
    }
}
