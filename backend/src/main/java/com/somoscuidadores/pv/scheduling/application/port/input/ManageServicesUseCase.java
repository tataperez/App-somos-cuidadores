package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase.AuditEntry;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceStatus;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Programación de servicios y su asignación (permiso SERVICIOS_GESTIONAR). */
public interface ManageServicesUseCase {

    PageResult<ServiceSummary> search(ServiceQuery query, PageQuery page);

    ServiceDetail get(UUID serviceId);

    ServiceDetail create(ServiceInput input, Actor actor);

    /** Cambia tipo, horario o instrucciones. La persona atendida no cambia: se cancela y se crea otro. */
    ServiceDetail update(UUID serviceId, long expectedVersion, ServiceInput input, Actor actor);

    /** Asignación directa: el trabajador queda asignado sin necesidad de aceptar. */
    ServiceDetail assign(UUID serviceId, UUID workerId, Actor actor);

    /** Propone el servicio a uno o varios trabajadores; el primero que acepta se lo queda. */
    ServiceDetail offer(UUID serviceId, Set<UUID> workerIds, Actor actor);

    /** Quita al trabajador asignado o retira las propuestas abiertas; el servicio vuelve a PENDIENTE. */
    ServiceDetail unassign(UUID serviceId, String reason, Actor actor);

    ServiceDetail cancel(UUID serviceId, String reason, Actor actor);

    List<AuditEntry> history(UUID serviceId);

    record ServiceQuery(LocalDate from, LocalDate to, ServiceStatus status, UUID workerId, UUID clientId,
                        String text) {
    }

    record ServiceInput(UUID careRecipientId, UUID serviceTypeId, LocalDate date, LocalTime startTime,
                        LocalTime endTime, String instructions) {
    }

    record ServiceSummary(UUID id, Instant start, Instant end, ServiceStatus status, String typeName,
                          UUID careRecipientId, String recipientName, String clientName, String address,
                          UUID workerId, String workerName, int openProposals) {
    }

    record RecipientView(UUID id, String fullName, UUID clientId, String clientName, String phone,
                         String careNotes) {
    }

    record AssignmentView(Assignment assignment, String workerName) {
    }

    record ServiceDetail(CareService service, String typeName, RecipientView recipient,
                         List<AssignmentView> assignments) {
    }
}
