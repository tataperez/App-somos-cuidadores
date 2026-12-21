package com.somoscuidadores.pv.scheduling.domain.model;

/** Hechos del historial de un periodo de asistencia hospitalaria. */
public enum CarePeriodEventKind {
    ALTA("Periodo programado"),
    PRORROGA("Prórroga"),
    CAMBIO_FIN("Cambio de la fecha de fin"),
    TRABAJADOR_ASIGNADO("Trabajador asignado"),
    TRABAJADOR_RETIRADO("Trabajador retirado"),
    MANTENER("Se mantiene activo"),
    FINALIZADO("Finalización confirmada");

    private final String label;

    CarePeriodEventKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
