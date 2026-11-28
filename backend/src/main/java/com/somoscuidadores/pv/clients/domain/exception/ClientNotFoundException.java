package com.somoscuidadores.pv.clients.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class ClientNotFoundException extends NotFoundException {

    public ClientNotFoundException() {
        super("cliente-no-encontrado", "El cliente no existe.");
    }
}
