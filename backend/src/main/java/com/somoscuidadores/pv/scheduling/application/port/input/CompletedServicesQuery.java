package com.somoscuidadores.pv.scheduling.application.port.input;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Servicios REALIZADOS (con horas reales completas) para tarifas y liquidaciones. */
public interface CompletedServicesQuery {

    /**
     * Servicios realizados cuyo inicio programado cae en [from, to] (días de Europe/Madrid), de un trabajador o de
     * un cliente (el otro filtro, nulo).
     */
    List<CompletedService> completed(LocalDate from, LocalDate to, UUID workerId, UUID clientId);

    /** Ese servicio si está REALIZADO (con horas reales completas). */
    java.util.Optional<CompletedService> completedService(UUID serviceId);

    record CompletedService(UUID serviceId, UUID assignmentId, UUID workerId, UUID clientId, UUID serviceTypeId,
                            com.somoscuidadores.pv.shared.domain.model.ServiceCategory category,
                            String typeName, String recipientName, String workerName, String clientName,
                            Instant scheduledStart,
                            Instant scheduledEnd, Instant actualStart, Instant actualEnd) {
    }
}
