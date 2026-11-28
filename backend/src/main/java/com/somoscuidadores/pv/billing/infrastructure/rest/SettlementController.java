package com.somoscuidadores.pv.billing.infrastructure.rest;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementDetail;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementQuery;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementSummary;
import com.somoscuidadores.pv.billing.domain.model.Party;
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

    record SummaryResponse(UUID id, Party party, UUID partyId, String partyName, LocalDate periodFrom,
                           LocalDate periodTo, SettlementStatus status, BigDecimal total, int lines,
                           int linesWithIssues, Instant createdAt) {

        static SummaryResponse from(SettlementSummary v) {
            var s = v.settlement();
            return new SummaryResponse(s.id(), s.party(), s.partyId(), v.partyName(), s.periodFrom(), s.periodTo(),
                s.status(), s.total(), v.lines(), v.linesWithIssues(), s.createdAt());
        }
    }

    record LineResponse(UUID id, UUID serviceId, Instant serviceStart, String label, int minutes, int nightMinutes,
                        int holidayMinutes, BigDecimal hourlyAmount, BigDecimal perKmAmount, BigDecimal nightPct,
                        BigDecimal holidayPct, BigDecimal baseAmount, BigDecimal supplementAmount, BigDecimal km,
                        BigDecimal kmAmount, BigDecimal total, List<String> issues) {
    }

    record AdjustmentResponse(UUID id, BigDecimal amount, String reason, Instant createdAt) {
    }

    record DetailResponse(UUID id, Party party, UUID partyId, String partyName, LocalDate periodFrom,
                          LocalDate periodTo, SettlementStatus status, BigDecimal linesTotal,
                          BigDecimal adjustmentsTotal, BigDecimal total, Instant createdAt, Instant approvedAt,
                          Instant paidAt, Instant cancelledAt, String cancelReason, long version,
                          List<LineResponse> lines, List<AdjustmentResponse> adjustments) {

        static DetailResponse from(SettlementDetail d) {
            var s = d.settlement();
            return new DetailResponse(s.id(), s.party(), s.partyId(), d.partyName(), s.periodFrom(), s.periodTo(),
                s.status(), s.linesTotal(), s.adjustmentsTotal(), s.total(), s.createdAt(), s.approvedAt(),
                s.paidAt(), s.cancelledAt(), s.cancelReason(), s.version(),
                d.lines().stream().map(l -> new LineResponse(l.id(), l.serviceId(), l.serviceStart(), l.label(),
                    l.minutes(), l.nightMinutes(), l.holidayMinutes(), l.hourlyAmount(), l.perKmAmount(),
                    l.nightPct(), l.holidayPct(), l.baseAmount(), l.supplementAmount(), l.km(), l.kmAmount(),
                    l.total(), l.issues())).toList(),
                d.adjustments().stream().map(a -> new AdjustmentResponse(a.id(), a.amount(), a.reason(),
                    a.createdAt())).toList());
        }
    }

    @GetMapping
    List<SummaryResponse> search(@RequestParam(required = false) Party party,
                                 @RequestParam(required = false) SettlementStatus status,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                 LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                 LocalDate to) {
        return settlements.search(new SettlementQuery(party, status, from, to)).stream()
            .map(SummaryResponse::from).toList();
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

    @PostMapping("/{id}/pay")
    @Operation(summary = "Marca como pagada (o cobrada) una liquidación aprobada")
    DetailResponse pay(@PathVariable UUID id, @RequestBody VersionRequest body, @AuthenticationPrincipal Jwt jwt,
                       HttpServletRequest request) {
        return DetailResponse.from(settlements.markPaid(id, RequestVersion.required(body.version()),
            RequestActor.of(jwt, request)));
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
