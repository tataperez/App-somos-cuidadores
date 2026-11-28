package com.somoscuidadores.pv.workers.application.port.input;

import com.somoscuidadores.pv.workers.domain.model.AbsenceStatus;
import com.somoscuidadores.pv.workers.domain.model.AbsenceType;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Consulta de trabajadores para otros módulos (p. ej. asignar servicios). */
public interface WorkerDirectoryUseCase {

    Optional<WorkerInfo> find(UUID workerId);

    Optional<WorkerInfo> findByUser(UUID userId);

    Map<UUID, WorkerInfo> findAll(Collection<UUID> workerIds);

    /** Trabajadores de alta que coinciden con el texto (nombre), por orden alfabético. */
    List<WorkerInfo> searchActive(String text, int limit);

    /** Ausencias SOLICITADAS o APROBADAS que tocan el rango de días [from, to]. */
    Map<UUID, List<AbsencePeriod>> blockingAbsences(Collection<UUID> workerIds, LocalDate from, LocalDate to);

    /** Disponibilidad semanal habitual de cada trabajador (lista vacía = no registrada). */
    Map<UUID, List<AvailabilitySlot>> availability(Collection<UUID> workerIds);

    record AbsencePeriod(UUID id, UUID workerId, AbsenceType type, LocalDate startDate, LocalDate endDate,
                         AbsenceStatus status) {
    }

    /** @param hasAccess tiene usuario en la app (necesario para recibir y aceptar propuestas) */
    record WorkerInfo(UUID id, String fullName, String phone, boolean active, boolean hasAccess) {
    }
}
