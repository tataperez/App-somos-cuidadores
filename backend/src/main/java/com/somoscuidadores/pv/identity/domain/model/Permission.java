package com.somoscuidadores.pv.identity.domain.model;

/** Permisos de la aplicación. Se conceden a través del rol (ver {@link Role}). */
public enum Permission {
    USUARIOS_GESTIONAR,
    CLIENTES_GESTIONAR,
    TRABAJADORES_GESTIONAR,
    SERVICIOS_GESTIONAR,
    CALENDARIO_VER_TODO,
    TARIFAS_GESTIONAR,
    LIQUIDACIONES_GESTIONAR,
    AUDITORIA_VER,
    AGENDA_PROPIA
}
