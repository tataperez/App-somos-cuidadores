package com.somoscuidadores.pv.notifications.domain.model;

/** Tipos de aviso. */
public enum NotificationKind {
    /** Al trabajador: hay un servicio que puede aceptar. */
    SERVICIO_DISPONIBLE,
    /** Al trabajador: confirmación de que el servicio es suyo (aceptado o asignado por la oficina). */
    SERVICIO_CONFIRMADO,
    /** Al trabajador: el servicio que se le ofreció ya no está disponible (otra persona lo aceptó o se retiró). */
    SERVICIO_NO_DISPONIBLE,
    /** Al trabajador: un servicio suyo se ha cancelado o se le ha quitado. */
    SERVICIO_CANCELADO,
    /** A la oficina: un trabajador ha aceptado un servicio. */
    SERVICIO_ACEPTADO
}
