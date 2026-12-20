package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServiceTypesUseCase;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/service-types")
@PreAuthorize("hasAuthority('SERVICIOS_GESTIONAR')")
@Tag(name = "Tipos de servicio")
class ServiceTypeController {

    private final ManageServiceTypesUseCase types;

    ServiceTypeController(ManageServiceTypesUseCase types) {
        this.types = types;
    }

    record TypeRequest(String name, Boolean active, ServiceCategory category) {
    }

    @GetMapping
    List<ServiceType> list(@RequestParam(defaultValue = "false") boolean includeInactive) {
        return types.list(includeInactive);
    }

    @PostMapping
    ResponseEntity<ServiceType> create(@RequestBody TypeRequest body, @AuthenticationPrincipal Jwt jwt,
                                       HttpServletRequest request) {
        return ResponseEntity.status(201).body(types.create(body.name(), body.category(), RequestActor.of(jwt, request)));
    }

    @PatchMapping("/{id}")
    ServiceType update(@PathVariable UUID id, @RequestBody TypeRequest body, @AuthenticationPrincipal Jwt jwt,
                       HttpServletRequest request) {
        return types.update(id, body.name(), body.active(), body.category(), RequestActor.of(jwt, request));
    }
}
