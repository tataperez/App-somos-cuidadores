package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase.AgendaItem;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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

    MyAgendaController(WorkerAgendaUseCase agenda) {
        this.agenda = agenda;
    }

    record NoteRequest(String note) {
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
}
