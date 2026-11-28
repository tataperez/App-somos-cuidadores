package com.somoscuidadores.pv.mileage.infrastructure.rest;

import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase;
import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageQuery;
import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageView;
import com.somoscuidadores.pv.mileage.domain.model.MileageKind;
import com.somoscuidadores.pv.mileage.domain.model.MileageStatus;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestVersion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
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
@RequestMapping("/api/v1/mileage")
@PreAuthorize("hasAuthority('SERVICIOS_GESTIONAR')")
@Tag(name = "Kilómetros", description = "Km calculados por mapas, declarados y autorizados")
class MileageController {

    private final ManageMileageUseCase mileage;

    MileageController(ManageMileageUseCase mileage) {
        this.mileage = mileage;
    }

    record AuthorizeRequest(BigDecimal km, String reason, Long version) {
    }

    record BillableRequest(Boolean billable, Long version) {
    }

    record MileageResponse(UUID id, UUID serviceId, UUID assignmentId, UUID workerId, String workerName,
                           String recipientName, String typeName, Instant serviceStart, MileageKind kind,
                           MileageStatus status, String originAddress, String destinationAddress,
                           BigDecimal kmCalculated, Integer travelMinutes, String routingProvider,
                           String calculationError, BigDecimal kmDeclared, BigDecimal kmAuthorized,
                           Instant authorizedAt, String authorizationReason, BigDecimal effectiveKm,
                           boolean billableToClient, boolean payableToWorker, long version) {

        static MileageResponse from(MileageView v) {
            var m = v.record();
            return new MileageResponse(m.id(), m.serviceId(), m.assignmentId(), m.workerId(), v.workerName(),
                v.recipientName(), v.typeName(), v.serviceStart(), m.kind(), m.status(), m.originAddress(),
                m.destinationAddress(), m.kmCalculated(), m.travelMinutes(), m.routingProvider(),
                m.calculationError(), m.kmDeclared(), m.kmAuthorized(), m.authorizedAt(), m.authorizationReason(),
                m.effectiveKm(), m.billableToClient(), m.payableToWorker(), m.version());
        }
    }

    @GetMapping
    @Operation(summary = "Km por fecha del servicio, servicio, trabajador o estado (PENDIENTE = por revisar)")
    List<MileageResponse> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID serviceId,
            @RequestParam(required = false) UUID workerId,
            @RequestParam(required = false) MileageStatus status) {
        return mileage.search(new MileageQuery(from, to, serviceId, workerId, status)).stream()
            .map(MileageResponse::from).toList();
    }

    @PutMapping("/{id}/authorized")
    @PreAuthorize("hasAuthority('KILOMETROS_AUTORIZAR')")
    @Operation(summary = "Fija los km que cuentan (corrección o entrada manual); motivo obligatorio")
    MileageResponse authorize(@PathVariable UUID id, @RequestBody AuthorizeRequest body,
                              @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return MileageResponse.from(mileage.authorize(id, RequestVersion.required(body.version()), body.km(),
            body.reason(), RequestActor.of(jwt, request)));
    }

    @PutMapping("/{id}/billable")
    @PreAuthorize("hasAuthority('KILOMETROS_AUTORIZAR')")
    @Operation(summary = "Marca si estos km se cobran al cliente")
    MileageResponse billable(@PathVariable UUID id, @RequestBody BillableRequest body,
                             @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        if (body.billable() == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica si los km se cobran al cliente.");
        }
        return MileageResponse.from(mileage.setBillable(id, RequestVersion.required(body.version()),
            body.billable(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/recalculate")
    @Operation(summary = "Vuelve a pedir la ruta al proveedor de mapas (si aún no hay km calculados)")
    MileageResponse recalculate(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
                                HttpServletRequest request) {
        return MileageResponse.from(mileage.recalculate(id, RequestActor.of(jwt, request)));
    }
}
