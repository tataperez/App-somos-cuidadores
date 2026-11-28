package com.somoscuidadores.pv.workers.infrastructure.rest;

import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.workers.application.port.input.ManageAbsencesUseCase;
import com.somoscuidadores.pv.workers.infrastructure.rest.WorkerDtos.AbsenceResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/absences")
@PreAuthorize("hasAuthority('TRABAJADORES_GESTIONAR')")
@Tag(name = "Ausencias", description = "Solicitudes de ausencia pendientes y su decisión")
class AbsenceController {

    private final ManageAbsencesUseCase absences;

    AbsenceController(ManageAbsencesUseCase absences) {
        this.absences = absences;
    }

    @GetMapping("/pending")
    @Operation(summary = "Solicitudes pendientes de decisión")
    List<AbsenceResponse> pending() {
        return absences.pending().stream().map(AbsenceResponse::from).toList();
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Aprueba una solicitud")
    AbsenceResponse approve(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return AbsenceResponse.from(absences.approve(id, RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Rechaza una solicitud")
    AbsenceResponse reject(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return AbsenceResponse.from(absences.reject(id, RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancela una ausencia solicitada o aprobada")
    AbsenceResponse cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return AbsenceResponse.from(absences.cancel(id, RequestActor.of(jwt, request)));
    }
}
