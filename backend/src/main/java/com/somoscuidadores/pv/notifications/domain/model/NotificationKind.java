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
    BIENVENIDA,
    /** A la oficina: un trabajador ha finalizado un servicio (con la hora real). */
    SERVICIO_FINALIZADO,
    /** A la oficina: un trabajador ha llegado al punto de recogida. */
    SERVICIO_LLEGADA,
    /** A la oficina: un trabajador ya no puede hacer un servicio que tenía asignado (con el motivo). */
    SERVICIO_DESISTIDO,
    /** Al trabajador: la oficina ha cambiado un servicio suyo (horario, destino, instrucciones...). */
    SERVICIO_MODIFICADO,
    /** A la oficina: mañana termina el periodo previsto de una asistencia hospitalaria. */
    PERIODO_FIN_PREVISTO;

    /**
     * Si se envía también por correo. Los avisos de trabajo (servicios, cambios, recordatorios...) van solo a la app y
     * por push: la comunicación de los servicios se hace en la aplicación. Por correo solo sale la bienvenida, que
     * lleva el acceso a la app.
     */
    public boolean byEmail() {
        return this == BIENVENIDA;
    }
}
