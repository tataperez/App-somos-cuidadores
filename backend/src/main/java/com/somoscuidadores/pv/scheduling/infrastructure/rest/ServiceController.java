package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase.AuditEntry;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.CandidateView;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ConflictView;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceDetail;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceInput;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceSummary;
import com.somoscuidadores.pv.scheduling.application.port.input.ServiceExecutionUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ServiceExecutionUseCase.ExecutionInput;
import com.somoscuidadores.pv.scheduling.domain.model.ExecutionSource;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceExecution;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentSource;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentStatus;
import com.somoscuidadores.pv.scheduling.domain.model.ServicePhase;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceStatus;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestVersion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/services")
@PreAuthorize("hasAuthority('SERVICIOS_GESTIONAR')")
@Tag(name = "Servicios", description = "Programación de servicios, asignación y propuestas a trabajadores")
class ServiceController {

    private final ManageServicesUseCase services;
    private final ServiceExecutionUseCase execution;

    ServiceController(ManageServicesUseCase services, ServiceExecutionUseCase execution) {
        this.services = services;
        this.execution = execution;
    }

    // ------------------------------------------------------------------ DTO

    /** {@code date} + horas en Europe/Madrid; si {@code endTime <= startTime} termina al día siguiente. */
    /** Sin {@code endTime}: fin abierto, con {@code estimatedMinutes} (opcional) solo para planificar. */
    record ServiceRequest(UUID careRecipientId, UUID serviceTypeId, LocalDate date, LocalTime startTime,
                          LocalTime endTime, String instructions, Integer estimatedMinutes, String destination,
                          Long version) {

        ServiceInput toInput() {
            return new ServiceInput(careRecipientId, serviceTypeId, date, startTime, endTime, instructions,
                estimatedMinutes, destination);
        }
    }

    record WorkerRequest(UUID workerId) {
    }

    record OfferRequest(Set<UUID> workerIds) {
    }

    record ReasonRequest(String reason) {
    }

    /** Horas reales que registra o corrige la oficina (Europe/Madrid); el motivo es obligatorio. */
    record ExecutionRequest(LocalDate date, LocalTime startTime, LocalTime endTime, String note, BigDecimal serviceKm,
                            String reason) {
    }

    /** {@code differenceMinutes}: reales − programados (positivo si duró más de lo previsto). */
    record ExecutionResponse(Instant actualStart, Instant actualEnd, Long actualMinutes, Long differenceMinutes,
                             ExecutionSource startSource, ExecutionSource endSource, String note,
                             Instant startSyncedAt, Instant endSyncedAt) {

        static ExecutionResponse from(ServiceExecution e, long scheduledMinutes) {
            if (e == null) {
                return null;
            }
            Long minutes = e.actualMinutes();
            return new ExecutionResponse(e.actualStart(), e.actualEnd(), minutes,
                minutes == null ? null : minutes - scheduledMinutes, e.startSource(), e.endSource(), e.note(),
                e.startSyncedAt(), e.endSyncedAt());
        }
    }

    record AssignmentResponse(UUID id, UUID workerId, String workerName, AssignmentSource source,
                              AssignmentStatus status, String responseNote, Instant respondedAt, Instant createdAt) {
    }

    record RecipientResponse(UUID id, String fullName, UUID clientId, String clientName, String phone,
                             String careNotes) {
    }

    record ServiceResponse(UUID id, RecipientResponse recipient, UUID serviceTypeId, String typeName, LocalDate date,
                           LocalTime startTime, LocalTime endTime, Instant start, Instant end, boolean overnight,
                           long durationMinutes, String address, String instructions, ServiceStatus status,
                           String cancelReason, Instant cancelledAt, long version,
                           List<AssignmentResponse> assignments, ExecutionResponse execution, boolean endOpen,
                           TravelResponse travel, ServiceCategory typeCategory, String destination) {

        static ServiceResponse from(ServiceDetail d) {
            var s = d.service();
            var sch = s.schedule();
            var r = d.recipient();
            return new ServiceResponse(s.id(),
                new RecipientResponse(r.id(), r.fullName(), r.clientId(), r.clientName(), r.phone(), r.careNotes()),
                s.serviceTypeId(), d.typeName(), sch.date(), sch.startTime(), sch.endTime(), sch.start(), sch.end(),
                sch.overnight(), sch.duration().toMinutes(), s.address(), s.instructions(), s.status(),
                s.cancelReason(), s.cancelledAt(), s.version(),
                d.assignments().stream().map(v -> {
                    var a = v.assignment();
                    return new AssignmentResponse(a.id(), a.workerId(), v.workerName(), a.source(), a.status(),
                        a.responseNote(), a.respondedAt(), a.createdAt());
                }).toList(),
                ExecutionResponse.from(d.execution(), sch.duration().toMinutes()), sch.endOpen(),
                TravelResponse.from(d.travel()), d.typeCategory(), s.destination());
        }
    }

    // ------------------------------------------------------------------ endpoints

    @GetMapping
    @Operation(summary = "Servicios por rango de fechas (Europe/Madrid), estado, seguimiento, trabajador, cliente o texto")
    PageResult<ServiceSummary> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) ServiceStatus status,
            @RequestParam(required = false) UUID workerId,
            @RequestParam(required = false) UUID clientId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ServicePhase phase,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return services.search(new ServiceQuery(from, to, status, workerId, clientId, q, phase), new PageQuery(page, size));
    }

    @GetMapping("/conflicts")
    @Operation(summary = "Servicios asignados cuyo trabajador ya no puede hacerlos (ausencia o solape sobrevenidos)")
    List<ConflictView> conflicts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return services.conflicts(from, to);
    }

    @GetMapping("/{id}/candidates")
    @Operation(summary = "Trabajadores para este servicio con sus conflictos (bloqueantes) y avisos")
    List<CandidateView> candidates(@PathVariable UUID id, @RequestParam(required = false) String q) {
        return services.candidates(id, q);
    }

    @GetMapping("/{id}")
    ServiceResponse get(@PathVariable UUID id) {
        return ServiceResponse.from(services.get(id));
    }

    @PostMapping
    @Operation(summary = "Programa un servicio para una persona atendida (queda PENDIENTE de asignar)")
    ResponseEntity<ServiceResponse> create(@RequestBody ServiceRequest body, @AuthenticationPrincipal Jwt jwt,
                                           HttpServletRequest request) {
        ServiceResponse created = ServiceResponse.from(services.create(body.toInput(), RequestActor.of(jwt, request)));
        return ResponseEntity.created(URI.create("/api/v1/services/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Cambia tipo, horario o instrucciones (requiere la versión leída)")
    ServiceResponse update(@PathVariable UUID id, @RequestBody ServiceRequest body, @AuthenticationPrincipal Jwt jwt,
                           HttpServletRequest request) {
        return ServiceResponse.from(services.update(id, RequestVersion.required(body.version()), body.toInput(),
            RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/assign")
    @Operation(summary = "Asigna directamente a un trabajador")
    ServiceResponse assign(@PathVariable UUID id, @RequestBody WorkerRequest body, @AuthenticationPrincipal Jwt jwt,
                           HttpServletRequest request) {
        return ServiceResponse.from(services.assign(id, body.workerId(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/offer")
    @Operation(summary = "Propone el servicio a uno o varios trabajadores; el primero que acepta se lo queda")
    ServiceResponse offer(@PathVariable UUID id, @RequestBody OfferRequest body, @AuthenticationPrincipal Jwt jwt,
                          HttpServletRequest request) {
        return ServiceResponse.from(services.offer(id, body.workerIds(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/publish")
    @Operation(summary = "Publica a todos los trabajadores disponibles (con acceso y sin conflicto); el primero que acepta se lo queda")
    ServiceResponse publish(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ServiceResponse.from(services.publish(id, RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/unassign")
    @Operation(summary = "Quita al trabajador asignado o retira las propuestas; vuelve a PENDIENTE")
    ServiceResponse unassign(@PathVariable UUID id, @RequestBody(required = false) ReasonRequest body,
                             @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ServiceResponse.from(services.unassign(id, body == null ? null : body.reason(),
            RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancela el servicio (no se borra; el motivo es obligatorio)")
    ServiceResponse cancel(@PathVariable UUID id, @RequestBody ReasonRequest body, @AuthenticationPrincipal Jwt jwt,
                           HttpServletRequest request) {
        return ServiceResponse.from(services.cancel(id, body == null ? null : body.reason(),
            RequestActor.of(jwt, request)));
    }

    @PutMapping("/{id}/execution")
    @Operation(summary = "Registra o corrige las horas reales (si alguien olvidó fichar); queda REALIZADO")
    ServiceResponse recordExecution(@PathVariable UUID id, @RequestBody ExecutionRequest body,
                                    @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ServiceResponse.from(execution.recordByOffice(id, new ExecutionInput(body.date(), body.startTime(),
            body.endTime(), body.note(), body.serviceKm(), body.reason()), RequestActor.of(jwt, request)));
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Historial de cambios del servicio")
    List<AuditEntry> history(@PathVariable UUID id) {
        return services.history(id);
    }
}
