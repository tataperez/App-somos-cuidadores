package com.somoscuidadores.pv.identity.domain.model;

/** Permisos de la aplicación. Se conceden a través del rol (ver {@link Role}). */
public enum Permission {
    USUARIOS_GESTIONAR,
    CLIENTES_GESTIONAR,
    TRABAJADORES_GESTIONAR,
    SERVICIOS_GESTIONAR,
    CALENDARIO_VER_TODO,
    /** Fijar km autorizados y si se cobran al cliente (afecta a importes): solo ADMINISTRADOR. */
    KILOMETROS_AUTORIZAR,
    TARIFAS_GESTIONAR,
    LIQUIDACIONES_GESTIONAR,
    AUDITORIA_VER,
    AGENDA_PROPIA
}
