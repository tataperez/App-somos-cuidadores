package com.somoscuidadores.pv.scheduling.domain.model;

/** Estado del servicio. Los cancelados se conservan. */
public enum ServiceStatus {
    PENDIENTE,
    OFERTADO,
    ASIGNADO,
    /** Con horas reales completas (entrada y salida). */
    REALIZADO,
    CANCELADO
}
