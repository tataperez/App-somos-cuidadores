package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.scheduling.application.port.input.ServiceExecutionUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase.AgendaItem;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Agenda y propuestas del propio trabajador. */
@RestController
@RequestMapping("/api/v1/workers/me")
@PreAuthorize("hasAuthority('AGENDA_PROPIA')")
@Tag(name = "Mi agenda")
class MyAgendaController {

    private final WorkerAgendaUseCase agenda;
    private final ServiceExecutionUseCase execution;

    MyAgendaController(WorkerAgendaUseCase agenda, ServiceExecutionUseCase execution) {
        this.agenda = agenda;
        this.execution = execution;
    }

    record NoteRequest(String note) {
    }

    /**
     * {@code serviceKm}: km recorridos durante el servicio (acompañamientos, recados), opcional.
     * {@code occurredAt}: solo si se finalizó sin conexión (hora guardada en el móvil); si no, cuenta la del servidor.
     */
    record CheckOutRequest(String note, BigDecimal serviceKm, Instant occurredAt) {
    }

    /** {@code occurredAt}: solo si se fichó sin conexión (hora guardada en el móvil). */
    record CheckInRequest(Instant occurredAt) {
    }

    @PostMapping("/services/{serviceId}/check-in")
    @Operation(summary = "Ficho la entrada (desde una hora antes del inicio)")
    AgendaItem checkIn(@PathVariable UUID serviceId, @RequestBody(required = false) CheckInRequest body,
                       @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return execution.checkIn(serviceId, body == null ? null : body.occurredAt(), RequestActor.of(jwt, request));
    }

    @PostMapping("/services/{serviceId}/check-out")
    @Operation(summary = "Finalizo el servicio: queda realizado y se avisa a la oficina (y al cliente, si lo pidió)")
    AgendaItem checkOut(@PathVariable UUID serviceId, @RequestBody(required = false) CheckOutRequest body,
                        @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return execution.checkOut(serviceId, body == null ? null : body.note(),
            body == null ? null : body.serviceKm(), body == null ? null : body.occurredAt(),
            RequestActor.of(jwt, request));
    }

    @GetMapping("/services")
    @Operation(summary = "Mis servicios asignados (por defecto, los próximos 30 días)")
    List<AgendaItem> services(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return agenda.myServices(RequestActor.of(jwt, request), from, to);
    }

    @GetMapping("/offers")
    @Operation(summary = "Servicios que me han propuesto y aún puedo aceptar")
    List<AgendaItem> offers(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return agenda.myOffers(RequestActor.of(jwt, request));
    }

    @PostMapping("/offers/{assignmentId}/accept")
    @Operation(summary = "Acepto la propuesta (si otra persona la aceptó antes: 409)")
    AgendaItem accept(@PathVariable UUID assignmentId, @RequestBody(required = false) NoteRequest body,
                      @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return agenda.acceptOffer(assignmentId, body == null ? null : body.note(), RequestActor.of(jwt, request));
    }

    @PostMapping("/offers/{assignmentId}/reject")
    @Operation(summary = "Rechazo la propuesta")
    ResponseEntity<Void> reject(@PathVariable UUID assignmentId, @RequestBody(required = false) NoteRequest body,
                                @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        agenda.rejectOffer(assignmentId, body == null ? null : body.note(), RequestActor.of(jwt, request));
        return ResponseEntity.noContent().build();
    }

    record GiveUpRequest(String reason) {
    }

    @PostMapping("/services/{serviceId}/give-up")
    @Operation(summary = "Ya no puedo hacer un servicio asignado (antes de iniciarlo): vuelve a la oficina con el motivo")
    ResponseEntity<Void> giveUp(@PathVariable UUID serviceId, @RequestBody(required = false) GiveUpRequest body,
                                @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        agenda.giveUp(serviceId, body == null ? null : body.reason(), RequestActor.of(jwt, request));
        return ResponseEntity.noContent().build();
    }
}
