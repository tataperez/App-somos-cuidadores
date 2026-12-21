package com.somoscuidadores.pv.shared.domain.model;

/**
 * Grupo de un tipo de servicio. Decide las tarifas estándar que se aplican (casas y traslados tienen las suyas),
 * los recordatorios (traslados) y el periodo de asistencia (hospitalaria).
 */
public enum ServiceCategory {
    CASA("Servicios de casas"),
    TRASLADO("Traslados"),
    HOSPITALARIA("Asistencia hospitalaria"),
    OTRO("Otros servicios");

    private final String label;

    ServiceCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
