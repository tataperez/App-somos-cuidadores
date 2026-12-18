package com.somoscuidadores.pv.billing.infrastructure.rest;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.PaymentInput;
import com.somoscuidadores.pv.billing.application.port.input.WorkerServiceSettlementUseCase;
import com.somoscuidadores.pv.billing.application.port.input.WorkerServiceSettlementUseCase.State;
import com.somoscuidadores.pv.billing.application.port.input.WorkerServiceSettlementUseCase.WorkerSettlementView;
import com.somoscuidadores.pv.billing.domain.model.Payment;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Liquidación del trabajador de cada servicio realizado (solo administración: nunca el propio trabajador). */
@RestController
@RequestMapping("/api/v1/services/{serviceId}/worker-settlement")
@PreAuthorize("hasAuthority('LIQUIDACIONES_GESTIONAR')")
@Tag(name = "Liquidación del trabajador", description = "Cálculo automático o importe manual, confirmación y pago")
class WorkerServiceSettlementController {

    private final WorkerServiceSettlementUseCase settlements;

    WorkerServiceSettlementController(WorkerServiceSettlementUseCase settlements) {
        this.settlements = settlements;
    }

    record FinalAmountRequest(BigDecimal amount, String reason) {
    }

    record VersionRequest(Long version, String reason) {
    }

    record PayRequest(Long version, LocalDate paidOn, Payment.Method method, String reference) {
    }

    record ChangeResponse(BigDecimal amount, String reason, String by, Instant at) {
    }

    record PaymentResponse(UUID id, BigDecimal amount, LocalDate paidOn, Payment.Method method, String reference,
                           Instant createdAt) {
    }

    record ViewResponse(UUID serviceId, boolean completed, State state, UUID settlementId, Long version,
                        boolean perService, String workerName, SettlementController.LineResponse line,
                        BigDecimal calculatedAmount, BigDecimal finalAmount, BigDecimal difference, boolean manual,
                        BigDecimal paid, BigDecimal outstanding, Instant approvedAt, Instant paidAt,
                        List<ChangeResponse> changes, List<PaymentResponse> payments) {

        static ViewResponse from(WorkerSettlementView v) {
            return new ViewResponse(v.serviceId(), v.completed(), v.state(), v.settlementId(), v.version(),
                v.perService(), v.workerName(), v.line() == null ? null : SettlementController.LineResponse.from(v.line()),
                v.calculatedAmount(), v.finalAmount(), v.difference(), v.manual(), v.paid(), v.outstanding(),
                v.approvedAt(), v.paidAt(),
                v.changes().stream().map(c -> new ChangeResponse(c.amount(), c.reason(), c.by(), c.at())).toList(),
                v.payments().stream().map(p -> new PaymentResponse(p.id(), p.amount(), p.paidOn(), p.method(),
                    p.reference(), p.createdAt())).toList());
        }
    }

    @GetMapping
    @Operation(summary = "Estado, cálculo (guardado o provisional), importe final, cambios y pagos")
    ViewResponse get(@PathVariable UUID serviceId) {
        return ViewResponse.from(settlements.view(serviceId));
    }

    @PostMapping("/calculate")
    @Operation(summary = "Calcula automáticamente y guarda la liquidación (con la tarifa copiada)")
    ViewResponse calculate(@PathVariable UUID serviceId, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ViewResponse.from(settlements.calculate(serviceId, RequestActor.of(jwt, request)));
    }

    @PutMapping("/final-amount")
    @Operation(summary = "Importe manual o modificación del calculado; se conserva el cálculo original y el motivo")
    ViewResponse finalAmount(@PathVariable UUID serviceId, @RequestBody FinalAmountRequest body,
                             @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ViewResponse.from(settlements.setFinalAmount(serviceId, body.amount(), body.reason(),
            RequestActor.of(jwt, request)));
    }

    @PostMapping("/recalculate")
    @Operation(summary = "Vuelve a calcular (p. ej. tras revisar km); si el importe se fijó a mano, se mantiene")
    ViewResponse recalculate(@PathVariable UUID serviceId, @AuthenticationPrincipal Jwt jwt,
                             HttpServletRequest request) {
        return ViewResponse.from(settlements.recalculate(serviceId, RequestActor.of(jwt, request)));
    }

    @PostMapping("/confirm")
    @Operation(summary = "Confirma la liquidación (no es pagarla): el importe queda fijado")
    ViewResponse confirm(@PathVariable UUID serviceId, @RequestBody VersionRequest body,
                         @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ViewResponse.from(settlements.confirm(serviceId, RequestVersion.required(body.version()),
            RequestActor.of(jwt, request)));
    }

    @PostMapping("/pay")
    @Operation(summary = "Marca como PAGADA con fecha, forma y referencia del pago")
    ViewResponse pay(@PathVariable UUID serviceId, @RequestBody PayRequest body, @AuthenticationPrincipal Jwt jwt,
                     HttpServletRequest request) {
        return ViewResponse.from(settlements.pay(serviceId, RequestVersion.required(body.version()),
            new PaymentInput(null, body.paidOn(), body.method(), body.reference()), RequestActor.of(jwt, request)));
    }

    @PostMapping("/cancel")
    @Operation(summary = "Anula la liquidación (con motivo); el servicio vuelve a quedar pendiente de liquidar")
    ViewResponse cancel(@PathVariable UUID serviceId, @RequestBody VersionRequest body,
                        @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ViewResponse.from(settlements.cancel(serviceId, RequestVersion.required(body.version()),
            body.reason(), RequestActor.of(jwt, request)));
    }
}
