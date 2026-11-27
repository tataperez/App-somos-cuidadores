package com.somoscuidadores.pv.identity.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;

public class UserNotFoundException extends NotFoundException {

    public UserNotFoundException() {
        super("usuario-no-encontrado", "El usuario no existe.");
    }
}
