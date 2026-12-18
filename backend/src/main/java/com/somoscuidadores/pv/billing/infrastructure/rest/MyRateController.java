package com.somoscuidadores.pv.billing.infrastructure.rest;

import com.somoscuidadores.pv.billing.application.port.input.MyRateQuery;
import com.somoscuidadores.pv.billing.application.port.input.MyRateQuery.MyRate;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workers/me")
@PreAuthorize("hasAuthority('AGENDA_PROPIA')")
@Tag(name = "Mi agenda")
class MyRateController {

    private final MyRateQuery rates;

    MyRateController(MyRateQuery rates) {
        this.rates = rates;
    }

    @GetMapping("/rate")
    @Operation(summary = "Mi tarifa vigente (propia o general), para valorar los servicios ofrecidos; 204 si no hay")
    ResponseEntity<MyRate> myRate(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return rates.myRate(RequestActor.of(jwt, request)).map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
