package com.somoscuidadores.pv.shared.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;

/** Bloqueo optimista: las modificaciones deben indicar la versión que el usuario tenía en pantalla. */
public final class RequestVersion {

    private RequestVersion() {
    }

    public static long required(Long version) {
        if (version == null || version < 0) {
            throw new InvalidInputException("version-obligatoria",
                "Falta la versión de los datos. Vuelve a cargarlos e inténtalo de nuevo.");
        }
        return version;
    }
}
