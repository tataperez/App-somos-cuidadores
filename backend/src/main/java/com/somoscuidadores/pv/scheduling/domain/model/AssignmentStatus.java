package com.somoscuidadores.pv.scheduling.domain.model;

/**
 * PROPUESTA (esperando respuesta), ACTIVA (lo hará), RECHAZADA, RETIRADA (otra persona aceptó o la oficina la quitó),
 * ANULADA (desasignado o servicio cancelado), DESISTIDA (el trabajador la aceptó y después no puede hacerlo).
 */
public enum AssignmentStatus {
    PROPUESTA,
    ACTIVA,
    RECHAZADA,
    RETIRADA,
    ANULADA,
    DESISTIDA
}
