package com.somoscuidadores.pv.scheduling.application.port.output;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceSummary;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase.AgendaItem;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.BusySlot;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceExecution;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServiceRepository {

    // ------------------------------------------------------------------ servicios

    /** @param now para el seguimiento (en curso, sin finalizar...) */
    PageResult<ServiceSummary> search(ServiceQuery query, PageQuery page, Instant now);

    Optional<CareService> findById(UUID id);

    /** SELECT ... FOR UPDATE: serializa asignaciones y aceptaciones simultáneas del mismo servicio. */
    Optional<CareService> lockById(UUID id);

    void insert(CareService service);

    void update(CareService service, long expectedVersion);

    // ------------------------------------------------------------------ asignaciones

    List<Assignment> assignmentsOf(UUID serviceId);

    Optional<Assignment> findAssignment(UUID assignmentId);

    void insertAssignment(Assignment assignment);

    void updateAssignment(Assignment assignment);

    /** Servicios ASIGNADOS al trabajador que se solapan con [from, to). */
    List<AgendaItem> agendaOf(UUID workerId, Instant from, Instant to);

    /** Propuestas abiertas al trabajador de servicios que aún no han empezado. */
    List<AgendaItem> offersOf(UUID workerId, Instant now);

    // ------------------------------------------------------------------ conflictos (Fase 6)

    /** Bloqueo transaccional por trabajador: serializa asignaciones simultáneas a la misma persona. */
    void lockWorkerSchedule(UUID workerId);

    /** Servicios ASIGNADOS a esos trabajadores que tocan [from, to), sin contar {@code excludeServiceId}. */
    java.util.Map<UUID, List<BusySlot>> busySlots(java.util.Collection<UUID> workerIds, Instant from, Instant to,
                                                 UUID excludeServiceId);

    /** Servicios asignados en [from, to) con su trabajador (para revisar conflictos sobrevenidos). */
    List<AssignedService> assignedBetween(Instant from, Instant to);

    record AssignedService(UUID serviceId, UUID workerId, Instant start, Instant end, String address,
                           String recipientName, String typeName) {
    }

    // ------------------------------------------------------------------ horas reales (Fase 7)

    Optional<ServiceExecution> findExecution(UUID serviceId);

    void insertExecution(ServiceExecution execution);

    void updateExecution(ServiceExecution execution, long expectedVersion);

    /** Último servicio del trabajador que termina en [dayStart, start] (para el desplazamiento desde él). */
    Optional<PreviousService> previousService(UUID workerId, UUID serviceId, Instant dayStart, Instant start);

    record PreviousService(UUID serviceId, String address) {
    }

    /** Servicios REALIZADOS con inicio programado en [from, to), filtrados por trabajador, cliente o servicio. */
    List<com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService> completed(
        Instant from, Instant to, UUID workerId, UUID clientId, UUID serviceId);

    // ------------------------------------------------------------------ tipos

    List<ServiceType> types(boolean includeInactive);

    Optional<ServiceType> findType(UUID id);

    boolean typeCodeExists(String code);

    void insertType(ServiceType type);

    void updateType(ServiceType type);
}
