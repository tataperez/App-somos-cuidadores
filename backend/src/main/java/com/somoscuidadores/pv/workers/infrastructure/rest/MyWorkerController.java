package com.somoscuidadores.pv.workers.infrastructure.rest;

import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.workers.application.port.input.WorkerSelfServiceUseCase;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.AbsenceRequest;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.WorkerResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.web.bind.annotation.RestController;

/** Autoservicio del trabajador: solo su propia ficha, resuelta a partir de su usuario. */
@RestController
@RequestMapping("/api/v1/workers/me")
@PreAuthorize("hasAuthority('AGENDA_PROPIA')")
@Tag(name = "Mi ficha", description = "Datos, habilitaciones, disponibilidad y ausencias del propio trabajador")
class MyWorkerController {

    private final WorkerSelfServiceUseCase self;

    MyWorkerController(WorkerSelfServiceUseCase self) {
        this.self = self;
    }

    @GetMapping
    @Operation(summary = "Mi ficha")
    WorkerResponse me(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return WorkerResponse.forSelf(self.myProfile(RequestActor.of(jwt, request)));
    }

    @PostMapping("/absences")
    @Operation(summary = "Solicito una ausencia (queda pendiente de aprobación)")
    ResponseEntity<WorkerResponse> requestAbsence(@RequestBody AbsenceRequest body, @AuthenticationPrincipal Jwt jwt,
                                                  HttpServletRequest request) {
        return ResponseEntity.status(201).body(WorkerResponse.forSelf(
            self.requestAbsence(body.toInput(), RequestActor.of(jwt, request))));
    }

    @PostMapping("/absences/{id}/cancel")
    @Operation(summary = "Retiro una solicitud o una ausencia aprobada que aún no ha empezado")
    WorkerResponse cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return WorkerResponse.forSelf(self.cancelMyAbsence(id, RequestActor.of(jwt, request)));
    }
}
