package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.scheduling.application.port.input.TravelUseCase;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workers/me")
@PreAuthorize("hasAuthority('AGENDA_PROPIA')")
@Tag(name = "Mi agenda")
class MyTravelController {

    private final TravelUseCase travel;

    MyTravelController(TravelUseCase travel) {
        this.travel = travel;
    }

    /** {@code occurredAt}: solo si se pulsó sin conexión (hora del móvil). Cualquier otro dato se ignora. */
    record StepRequest(Instant occurredAt) {
    }

    @PostMapping("/services/{serviceId}/travel/start")
    @Operation(summary = "Inicio el desplazamiento al servicio (desde 3 h antes de la recogida)")
    TravelResponse start(@PathVariable UUID serviceId, @RequestBody(required = false) StepRequest body,
                         @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return TravelResponse.from(travel.start(serviceId, body == null ? null : body.occurredAt(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/services/{serviceId}/travel/arrive")
    @Operation(summary = "He llegado al punto de recogida")
    TravelResponse arrive(@PathVariable UUID serviceId, @RequestBody(required = false) StepRequest body,
                          @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return TravelResponse.from(travel.arrive(serviceId, body == null ? null : body.occurredAt(), RequestActor.of(jwt, request)));
    }
}
