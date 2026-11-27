package com.somoscuidadores.pv.identity.domain.model;

public enum RevokeReason {
    /** Sustituido por uno nuevo en una renovación normal. */
    ROTADO,
    CIERRE_SESION,
    /** Se presentó un token ya rotado: posible robo; se revoca toda la familia. */
    REUTILIZACION,
    /** Cambio de contraseña, rol o estado: se cierran todas las sesiones del usuario. */
    CAMBIO_CUENTA
}
