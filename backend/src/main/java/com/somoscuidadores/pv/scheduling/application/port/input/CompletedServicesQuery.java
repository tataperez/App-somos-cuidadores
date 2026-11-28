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

    record CompletedService(UUID serviceId, UUID assignmentId, UUID workerId, UUID clientId, UUID serviceTypeId,
                            String typeName, String recipientName, String workerName, Instant scheduledStart,
                            Instant scheduledEnd, Instant actualStart, Instant actualEnd) {
    }
}
