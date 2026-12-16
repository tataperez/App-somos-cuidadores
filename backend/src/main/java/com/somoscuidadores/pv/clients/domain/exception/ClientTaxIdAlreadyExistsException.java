package com.somoscuidadores.pv.clients.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class ClientTaxIdAlreadyExistsException extends ConflictException {

    public ClientTaxIdAlreadyExistsException() {
        super("nif-duplicado", "Ya existe un cliente con esa identificación.");
    }
}
