package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodDetail;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodInput;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodSummary;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodStatus;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestVersion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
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

@RestController
@RequestMapping("/api/v1/care-periods")
@PreAuthorize("hasAuthority('SERVICIOS_GESTIONAR')")
@Tag(name = "Asistencia hospitalaria", description = "Periodos de asistencia: un servicio por día, prórrogas y fin")
class CarePeriodController {

    private final ManageCarePeriodsUseCase periods;

    CarePeriodController(ManageCarePeriodsUseCase periods) {
        this.periods = periods;
    }

    @GetMapping
    @Operation(summary = "Periodos (los activos primero, por fin previsto)")
    List<PeriodSummary> list(@RequestParam(required = false) CarePeriodStatus status) {
        return periods.list(status);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Periodo con sus días (servicios) y su historial")
    PeriodDetail get(@PathVariable UUID id) {
        return periods.get(id);
    }

    @PostMapping
    @Operation(summary = "Programa un periodo: genera un servicio por día (asignado al trabajador, si se indica)")
    ResponseEntity<PeriodDetail> create(@RequestBody PeriodRequest body, @AuthenticationPrincipal Jwt jwt,
                                        HttpServletRequest request) {
        PeriodDetail d = periods.create(body.toInput(), RequestActor.of(jwt, request));
        return ResponseEntity.created(URI.create("/api/v1/care-periods/" + d.period().id())).body(d);
    }

    @PostMapping("/{id}/end-date")
    @Operation(summary = "Prorroga o adelanta el fin previsto")
    PeriodDetail changeEnd(@PathVariable UUID id, @RequestBody EndRequest body, @AuthenticationPrincipal Jwt jwt,
                           HttpServletRequest request) {
        return periods.changeEnd(id, RequestVersion.required(body.version()), body.date(), body.note(),
            RequestActor.of(jwt, request));
    }

    @PostMapping("/{id}/finish")
    @Operation(summary = "Confirma la finalización (último día de asistencia; por defecto hoy)")
    PeriodDetail finish(@PathVariable UUID id, @RequestBody EndRequest body, @AuthenticationPrincipal Jwt jwt,
                        HttpServletRequest request) {
        return periods.finish(id, RequestVersion.required(body.version()), body.date(), body.note(),
            RequestActor.of(jwt, request));
    }

    @PostMapping("/{id}/worker")
    @Operation(summary = "Asigna o cambia el trabajador de los días que aún no han empezado")
    PeriodDetail assignWorker(@PathVariable UUID id, @RequestBody WorkerRequest body, @AuthenticationPrincipal Jwt jwt,
                              HttpServletRequest request) {
        return periods.assignWorker(id, RequestVersion.required(body.version()), body.workerId(), body.note(),
            RequestActor.of(jwt, request));
    }

    @PostMapping("/{id}/remove-worker")
    @Operation(summary = "Retira al trabajador de los días que aún no han empezado")
    PeriodDetail removeWorker(@PathVariable UUID id, @RequestBody NoteRequest body, @AuthenticationPrincipal Jwt jwt,
                              HttpServletRequest request) {
        return periods.removeWorker(id, RequestVersion.required(body.version()), body.note(),
            RequestActor.of(jwt, request));
    }

    @PostMapping("/{id}/keep")
    @Operation(summary = "Mantiene el periodo activo tal cual (queda anotado y se retira el aviso de fin previsto)")
    PeriodDetail keep(@PathVariable UUID id, @RequestBody NoteRequest body, @AuthenticationPrincipal Jwt jwt,
                      HttpServletRequest request) {
        return periods.keepActive(id, RequestVersion.required(body.version()), body.note(),
            RequestActor.of(jwt, request));
    }

    record PeriodRequest(UUID careRecipientId, UUID serviceTypeId, UUID workerId, LocalDate startDate,
                         LocalDate expectedEndDate, LocalTime shiftStart, LocalTime shiftEnd, String place,
                         String notes) {

        PeriodInput toInput() {
            return new PeriodInput(careRecipientId, serviceTypeId, workerId, startDate, expectedEndDate, shiftStart,
                shiftEnd, place, notes);
        }
    }

    record EndRequest(LocalDate date, String note, Long version) {
    }

    record WorkerRequest(UUID workerId, String note, Long version) {
    }

    record NoteRequest(String note, Long version) {
    }
}
