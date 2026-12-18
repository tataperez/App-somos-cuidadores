package com.somoscuidadores.pv.billing.infrastructure.rest;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.PaymentInput;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementDetail;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementQuery;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementSummary;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Payment;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.billing.domain.model.SettlementStatus;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestVersion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
@RequestMapping("/api/v1/settlements")
@PreAuthorize("hasAuthority('LIQUIDACIONES_GESTIONAR')")
@Tag(name = "Liquidaciones", description = "Liquidaciones de trabajadores y cobros a clientes (no son nóminas ni facturas)")
class SettlementController {

    private final ManageSettlementsUseCase settlements;

    SettlementController(ManageSettlementsUseCase settlements) {
        this.settlements = settlements;
    }

    record CreateRequest(Party party, UUID partyId, LocalDate from, LocalDate to) {
    }

    record AdjustmentRequest(BigDecimal amount, String reason) {
    }

    record VersionRequest(Long version, String reason) {
    }

    /** Pago o cobro: sin importe se paga todo lo pendiente; sin fecha, hoy. */
    record PaymentRequest(Long version, BigDecimal amount, LocalDate paidOn, Payment.Method method,
                          String reference) {
    }

    record PaymentResponse(UUID id, BigDecimal amount, LocalDate paidOn, Payment.Method method, String reference,
                           Instant createdAt) {
    }

    record ReceivableResponse(UUID settlementId, UUID partyId, String partyName, LocalDate periodFrom,
                              LocalDate periodTo, BigDecimal total, BigDecimal paid, BigDecimal outstanding,
                              Instant approvedAt) {
    }

    record SummaryResponse(UUID id, Party party, UUID partyId, String partyName, LocalDate periodFrom,
                           LocalDate periodTo, SettlementStatus status, BigDecimal total, BigDecimal paidTotal,
                           int lines, int linesWithIssues, Instant createdAt) {

        static SummaryResponse from(SettlementSummary v) {
            var s = v.settlement();
            return new SummaryResponse(s.id(), s.party(), s.partyId(), v.partyName(), s.periodFrom(), s.periodTo(),
                s.status(), s.total(), s.paidTotal(), v.lines(), v.linesWithIssues(), s.createdAt());
        }
    }

    /**
     * Una línea: {@code minutes} cobrados/pagados (de ellos {@code weekendMinutes} a precio de fin de semana),
     * {@code timeAmount} = coste del tiempo, {@code kmAmount} = coste del desplazamiento.
     */
    record LineResponse(UUID id, UUID serviceId, Instant serviceStart, String label, int minutes, int weekendMinutes,
                        int nightMinutes, int holidayMinutes, BigDecimal hourlyAmount, BigDecimal weekendHourlyAmount,
                        BigDecimal perKmAmount, BigDecimal nightPct, BigDecimal holidayPct, BigDecimal baseAmount,
                        BigDecimal supplementAmount, BigDecimal timeAmount, BigDecimal km, BigDecimal kmAmount,
                        BigDecimal total, List<String> issues) {

        static LineResponse from(SettlementLine l) {
            return new LineResponse(l.id(), l.serviceId(), l.serviceStart(), l.label(), l.minutes(),
                l.weekendMinutes(), l.nightMinutes(), l.holidayMinutes(), l.hourlyAmount(), l.weekendHourlyAmount(),
                l.perKmAmount(), l.nightPct(), l.holidayPct(), l.baseAmount(), l.supplementAmount(), l.timeAmount(),
                l.km(), l.kmAmount(), l.total(), l.issues());
        }
    }

    record AdjustmentResponse(UUID id, BigDecimal amount, String reason, Instant createdAt) {
    }

    record DetailResponse(UUID id, Party party, UUID partyId, String partyName, LocalDate periodFrom,
                          LocalDate periodTo, SettlementStatus status, BigDecimal linesTotal,
                          BigDecimal adjustmentsTotal, BigDecimal total, BigDecimal paidTotal, BigDecimal outstanding,
                          Instant createdAt, Instant approvedAt, Instant paidAt, Instant cancelledAt,
                          String cancelReason, long version, List<LineResponse> lines,
                          List<AdjustmentResponse> adjustments, List<PaymentResponse> payments) {

        static DetailResponse from(SettlementDetail d) {
            var s = d.settlement();
            return new DetailResponse(s.id(), s.party(), s.partyId(), d.partyName(), s.periodFrom(), s.periodTo(),
                s.status(), s.linesTotal(), s.adjustmentsTotal(), s.total(), s.paidTotal(), s.outstanding(),
                s.createdAt(), s.approvedAt(), s.paidAt(), s.cancelledAt(), s.cancelReason(), s.version(),
                d.lines().stream().map(LineResponse::from).toList(),
                d.adjustments().stream().map(a -> new AdjustmentResponse(a.id(), a.amount(), a.reason(),
                    a.createdAt())).toList(),
                d.payments().stream().map(p -> new PaymentResponse(p.id(), p.amount(), p.paidOn(), p.method(),
                    p.reference(), p.createdAt())).toList());
        }
    }

    @GetMapping
    List<SummaryResponse> search(@RequestParam(required = false) Party party,
                                 @RequestParam(required = false) SettlementStatus status,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                 LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                 LocalDate to,
                                 @RequestParam(required = false) UUID partyId) {
        return settlements.search(new SettlementQuery(party, status, from, to, partyId)).stream()
            .map(SummaryResponse::from).toList();
    }

    @GetMapping("/worker-totals")
    @Operation(summary = "Por trabajador: liquidado, pagado, pendiente de pagar y borradores del periodo")
    List<ManageSettlementsUseCase.WorkerTotals> workerTotals(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return settlements.workerTotals(from, to);
    }

    @PostMapping
    @Operation(summary = "Crea un borrador con los servicios realizados del periodo aún no liquidados")
    ResponseEntity<DetailResponse> create(@RequestBody CreateRequest body, @AuthenticationPrincipal Jwt jwt,
                                          HttpServletRequest request) {
        DetailResponse d = DetailResponse.from(settlements.create(body.party(), body.partyId(), body.from(),
            body.to(), RequestActor.of(jwt, request)));
        return ResponseEntity.created(URI.create("/api/v1/settlements/" + d.id())).body(d);
    }

    @GetMapping("/{id}")
    DetailResponse get(@PathVariable UUID id) {
        return DetailResponse.from(settlements.get(id));
    }

    @PostMapping("/{id}/recalculate")
    @Operation(summary = "Vuelve a calcular un borrador (tarifas o km actualizados)")
    DetailResponse recalculate(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return DetailResponse.from(settlements.recalculate(id, RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/adjustments")
    @Operation(summary = "Añade un ajuste (positivo o negativo) con motivo")
    DetailResponse adjust(@PathVariable UUID id, @RequestBody AdjustmentRequest body, @AuthenticationPrincipal Jwt jwt,
                          HttpServletRequest request) {
        return DetailResponse.from(settlements.addAdjustment(id, body.amount(), body.reason(),
            RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Aprueba: las cifras quedan fijadas (422 si hay incidencias)")
    DetailResponse approve(@PathVariable UUID id, @RequestBody VersionRequest body, @AuthenticationPrincipal Jwt jwt,
                           HttpServletRequest request) {
        return DetailResponse.from(settlements.approve(id, RequestVersion.required(body.version()),
            RequestActor.of(jwt, request)));
    }

    @PostMapping({"/{id}/payments", "/{id}/pay"})
    @Operation(summary = "Registra un pago o cobro (también parcial); al cubrir el total pasa a PAGADA")
    DetailResponse pay(@PathVariable UUID id, @RequestBody PaymentRequest body, @AuthenticationPrincipal Jwt jwt,
                       HttpServletRequest request) {
        return DetailResponse.from(settlements.registerPayment(id, RequestVersion.required(body.version()),
            new PaymentInput(body.amount(), body.paidOn(), body.method(), body.reference()),
            RequestActor.of(jwt, request)));
    }

    @GetMapping("/receivables")
    @Operation(summary = "Cuentas por cobrar (party=CLIENTE, por defecto) o por pagar (TRABAJADOR)")
    List<ReceivableResponse> receivables(@RequestParam(required = false) Party party) {
        return settlements.receivables(party).stream().map(r -> new ReceivableResponse(r.settlementId(),
            r.partyId(), r.partyName(), r.periodFrom(), r.periodTo(), r.total(), r.paid(), r.outstanding(),
            r.approvedAt())).toList();
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Anula (motivo obligatorio); sus servicios quedan libres para otra liquidación")
    DetailResponse cancel(@PathVariable UUID id, @RequestBody VersionRequest body, @AuthenticationPrincipal Jwt jwt,
                          HttpServletRequest request) {
        return DetailResponse.from(settlements.cancel(id, RequestVersion.required(body.version()), body.reason(),
            RequestActor.of(jwt, request)));
    }

    @GetMapping("/{id}/export.csv")
    @Operation(summary = "Descarga en CSV para Excel")
    ResponseEntity<byte[]> export(@PathVariable UUID id) {
        byte[] csv = settlements.exportCsv(id).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("liquidacion-" + id.toString().substring(0, 8) + ".csv").build().toString())
            .body(csv);
    }
}
