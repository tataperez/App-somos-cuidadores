package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase.AuditEntry;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.Conflict;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceExecution;
import com.somoscuidadores.pv.scheduling.domain.model.ServicePhase;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceSchedule;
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

    /**
     * Publica el servicio a todos los trabajadores de alta con acceso a la app y sin conflicto de agenda bloqueante;
     * cada uno recibe un aviso y lo ve en su lista. Se asigna al primero que lo acepte.
     */
    ServiceDetail publish(UUID serviceId, Actor actor);

    /** Quita al trabajador asignado o retira las propuestas abiertas; el servicio vuelve a PENDIENTE. */
    ServiceDetail unassign(UUID serviceId, String reason, Actor actor);

    ServiceDetail cancel(UUID serviceId, String reason, Actor actor);

    List<AuditEntry> history(UUID serviceId);

    /** Trabajadores de alta para este servicio, cada uno con sus conflictos (bloqueantes o avisos). */
    List<CandidateView> candidates(UUID serviceId, String text);

    /** Servicios asignados en [from, to] cuyo trabajador ya no puede hacerlos (p. ej. baja registrada después). */
    List<ConflictView> conflicts(LocalDate from, LocalDate to);

    record CandidateView(UUID workerId, String fullName, String phone, boolean hasAccess, List<Conflict> conflicts) {
    }

    record ConflictView(UUID serviceId, Instant start, Instant end, String typeName, String recipientName,
                        UUID workerId, String workerName, List<String> reasons) {
    }

    /** {@code phase}: seguimiento de la ejecución (en curso, finalizados...), opcional. */
    record ServiceQuery(LocalDate from, LocalDate to, ServiceStatus status, UUID workerId, UUID clientId,
                        String text, ServicePhase phase) {
    }

    /**
     * Sin {@code endTime} el servicio es de fin abierto: la hora de fin la marca el trabajador al finalizar.
     * {@code estimatedMinutes}: duración aproximada solo para planificar (por defecto 2 h); no se cobra por ella.
     */
    record ServiceInput(UUID careRecipientId, UUID serviceTypeId, LocalDate date, LocalTime startTime,
                        LocalTime endTime, String instructions, Integer estimatedMinutes, String destination) {

        public ServiceInput(UUID careRecipientId, UUID serviceTypeId, LocalDate date, LocalTime startTime,
                            LocalTime endTime, String instructions, Integer estimatedMinutes) {
            this(careRecipientId, serviceTypeId, date, startTime, endTime, instructions, estimatedMinutes, null);
        }

        public ServiceInput(UUID careRecipientId, UUID serviceTypeId, LocalDate date, LocalTime startTime,
                            LocalTime endTime, String instructions) {
            this(careRecipientId, serviceTypeId, date, startTime, endTime, instructions, null);
        }

        public ServiceSchedule schedule() {
            return endTime == null
                ? ServiceSchedule.openEnded(date, startTime,
                    estimatedMinutes == null ? null : java.time.Duration.ofMinutes(estimatedMinutes))
                : ServiceSchedule.of(date, startTime, endTime);
        }
    }

    record ServiceSummary(UUID id, Instant start, Instant end, ServiceStatus status, String typeName,
                          UUID careRecipientId, String recipientName, String clientName, String address,
                          UUID workerId, String workerName, int openProposals, Instant actualStart,
                          Instant actualEnd, Long actualMinutes, boolean endedOffline, boolean overdue,
                          boolean endOpen) {
    }

    record RecipientView(UUID id, String fullName, UUID clientId, String clientName, String phone,
                         String careNotes) {
    }

    record AssignmentView(Assignment assignment, String workerName) {
    }

    /** {@code execution}: horas reales, nula si nadie ha fichado ni registrado horas. */
    record ServiceDetail(CareService service, String typeName,
                         com.somoscuidadores.pv.shared.domain.model.ServiceCategory typeCategory, RecipientView recipient,
                         List<AssignmentView> assignments, ServiceExecution execution,
                         com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel travel) {
    }
}
