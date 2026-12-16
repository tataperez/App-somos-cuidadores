package com.somoscuidadores.pv.workers.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;

public class EmailNotConfiguredException extends ConflictException {

    public EmailNotConfiguredException() {
        super("correo-no-configurado",
            "El envío de correo no está configurado, así que no se puede mandar la contraseña por correo. "
                + "Restablécela desde Usuarios y comunícala en persona o por teléfono.");
    }
}
