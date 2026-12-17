package com.somoscuidadores.pv.workers.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestVersion;
import com.somoscuidadores.pv.workers.application.port.input.ManageAbsencesUseCase;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WorkerSummary;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.AbsenceRequest;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.AccessRequest;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.QualificationRequest;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.SlotDto;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.WorkerRequest;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.WorkerResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workers")
@PreAuthorize("hasAuthority('TRABAJADORES_GESTIONAR')")
@Tag(name = "Trabajadores", description = "Fichas, habilitaciones, disponibilidad y ausencias")
class WorkerController {

    private final ManageWorkersUseCase workers;
    private final ManageAbsencesUseCase absences;

    WorkerController(ManageWorkersUseCase workers, ManageAbsencesUseCase absences) {
        this.workers = workers;
        this.absences = absences;
    }

    record StatusRequest(@NotNull(message = "Indica el estado") RecordStatus status) {
    }

    @GetMapping
    @Operation(summary = "Busca trabajadores por nombre, DNI/NIE, correo o teléfono")
    PageResult<WorkerSummary> search(@RequestParam(required = false) String q,
                                     @RequestParam(required = false) RecordStatus status,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        return workers.search(q, status, new PageQuery(page, size));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Ficha completa del trabajador")
    WorkerResponse get(@PathVariable UUID id) {
        return WorkerResponse.from(workers.get(id));
    }

    @PostMapping
    @Operation(summary = "Da de alta un trabajador")
    ResponseEntity<WorkerResponse> create(@RequestBody WorkerRequest body, @AuthenticationPrincipal Jwt jwt,
                                          HttpServletRequest request) {
        WorkerResponse created = WorkerResponse.from(workers.create(body.toData(), RequestActor.of(jwt, request)));
        return ResponseEntity.created(URI.create("/api/v1/workers/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifica la ficha (requiere la versión leída)")
    WorkerResponse update(@PathVariable UUID id, @RequestBody WorkerRequest body, @AuthenticationPrincipal Jwt jwt,
                          HttpServletRequest request) {
        return WorkerResponse.from(workers.update(id, RequestVersion.required(body.version()), body.toData(),
            RequestActor.of(jwt, request)));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Alta o baja del trabajador (la baja desactiva también su acceso a la app)")
    WorkerResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest body,
                                @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return WorkerResponse.from(workers.changeStatus(id, body.status(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/access")
    @PreAuthorize("hasAuthority('TRABAJADORES_GESTIONAR') and hasAuthority('USUARIOS_GESTIONAR')")
    @Operation(summary = "Crea el usuario de la app del trabajador con su correo y una contraseña inicial")
    WorkerResponse grantAccess(@PathVariable UUID id, @RequestBody AccessRequest body,
                               @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return WorkerResponse.from(workers.grantAccess(id, body.password(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/welcome")
    @Operation(summary = "Envía de nuevo la bienvenida (correo y app) con una contraseña provisional nueva")
    WelcomeResponse sendWelcome(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        var r = workers.sendWelcome(id, RequestActor.of(jwt, request));
        return new WelcomeResponse(WorkerResponse.from(r.worker()), r.provisionalPassword());
    }

    /** La contraseña provisional se muestra una sola vez a la oficina, por si el correo no llega. */
    record WelcomeResponse(WorkerResponse worker, String provisionalPassword) {
    }

    @PostMapping("/{id}/qualifications")
    @Operation(summary = "Añade una habilitación")
    ResponseEntity<WorkerResponse> addQualification(@PathVariable UUID id, @RequestBody QualificationRequest body,
                                                    @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ResponseEntity.status(201).body(WorkerResponse.from(
            workers.addQualification(id, body.toInput(), RequestActor.of(jwt, request))));
    }

    @DeleteMapping("/{id}/qualifications/{qualificationId}")
    @Operation(summary = "Elimina una habilitación registrada por error")
    WorkerResponse removeQualification(@PathVariable UUID id, @PathVariable UUID qualificationId,
                                       @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return WorkerResponse.from(workers.removeQualification(id, qualificationId, RequestActor.of(jwt, request)));
    }

    @PutMapping("/{id}/availability")
    @Operation(summary = "Sustituye la disponibilidad semanal completa")
    WorkerResponse replaceAvailability(@PathVariable UUID id, @RequestBody List<SlotDto> body,
                                       @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return WorkerResponse.from(workers.replaceAvailability(id,
            body == null ? List.of() : body.stream().map(SlotDto::toSlot).toList(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/absences")
    @Operation(summary = "Registra una ausencia ya aprobada (p. ej. una baja médica comunicada)")
    ResponseEntity<WorkerResponse> registerAbsence(@PathVariable UUID id, @RequestBody AbsenceRequest body,
                                                   @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ResponseEntity.status(201).body(WorkerResponse.from(
            absences.register(id, body.toInput(), RequestActor.of(jwt, request))));
    }
}
