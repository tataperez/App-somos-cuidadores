package com.somoscuidadores.pv.scheduling.domain.model;

/**
 * Seguimiento de la ejecución de los servicios asignados (filtro de la oficina). Se calcula con la hora actual;
 * un servicio nunca se da por terminado solo por haber pasado su hora prevista.
 */
public enum ServicePhase {
    /** Asignado, sin fichar la entrada y aún dentro de su horario. */
    PENDIENTE_INICIO,
    /** Entrada fichada, sin finalizar y aún dentro de su horario. */
    EN_CURSO,
    /** Finalizado (realizado). */
    FINALIZADO,
    /** Asignado y ya pasada su hora prevista de fin sin que el trabajador lo haya finalizado. */
    SIN_FINALIZAR
}
