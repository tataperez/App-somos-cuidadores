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
    SERVICIO_ACEPTADO,
    /** Al trabajador: el día anterior, recordatorio de su servicio. */
    SERVICIO_RECORDATORIO,
    /** Al trabajador: ya tiene acceso a la app (dirección y usuario; nunca la contraseña). */
    BIENVENIDA;

    /**
     * Si se envía también por correo. «Ya no disponible» va solo a la app y al push: puede llegar a decenas de
     * personas a la vez y el correo «disponible» que no se llegó a enviar ya se cancela.
     */
    public boolean byEmail() {
        return this != SERVICIO_NO_DISPONIBLE;
    }
}
