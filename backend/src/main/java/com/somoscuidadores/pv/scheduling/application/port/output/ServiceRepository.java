package com.somoscuidadores.pv.scheduling.application.port.output;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceSummary;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase.AgendaItem;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServiceRepository {

    // ------------------------------------------------------------------ servicios

    PageResult<ServiceSummary> search(ServiceQuery query, PageQuery page);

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

    // ------------------------------------------------------------------ tipos

    List<ServiceType> types(boolean includeInactive);

    Optional<ServiceType> findType(UUID id);

    boolean typeCodeExists(String code);

    void insertType(ServiceType type);

    void updateType(ServiceType type);
}
