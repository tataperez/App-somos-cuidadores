package com.somoscuidadores.pv.workers.domain.model;

/** SOLICITADA y APROBADA bloquean la agenda; RECHAZADA y CANCELADA no. */
public enum AbsenceStatus {
    SOLICITADA,
    APROBADA,
    RECHAZADA,
    CANCELADA
}
