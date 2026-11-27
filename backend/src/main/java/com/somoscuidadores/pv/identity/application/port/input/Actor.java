package com.somoscuidadores.pv.identity.application.port.input;

import java.util.Objects;
import java.util.UUID;

/** Quién ejecuta la operación (para permisos y auditoría). */
public record Actor(UUID userId, String email, String ipAddress) {

    public Actor {
        Objects.requireNonNull(userId, "userId");
    }
}
