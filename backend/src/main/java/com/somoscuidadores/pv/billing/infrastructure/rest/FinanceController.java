package com.somoscuidadores.pv.billing.infrastructure.rest;

import com.somoscuidadores.pv.billing.application.port.input.DailyKmQuery;
import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase;
import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase.FinanceReport;
import com.somoscuidadores.pv.billing.application.port.input.ServiceBillingQuery;
import com.somoscuidadores.pv.billing.application.port.input.ServiceBillingQuery.PartyBilling;
import com.somoscuidadores.pv.billing.domain.model.SettlementStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Detalle del cálculo de cada servicio e informe de ingresos, km y rentabilidad (solo administración). */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAuthority('LIQUIDACIONES_GESTIONAR')")
@Tag(name = "Facturación", description = "Cálculo por servicio, ingresos, kilómetros y rentabilidad")
class FinanceController {

    private final ServiceBillingQuery billing;
    private final FinanceReportUseCase reports;
    private final DailyKmQuery dailyKm;

    FinanceController(ServiceBillingQuery billing, FinanceReportUseCase reports, DailyKmQuery dailyKm) {
        this.billing = billing;
        this.reports = reports;
        this.dailyKm = dailyKm;
    }

    @GetMapping("/billing/km-daily")
    @Operation(summary = "Km de cada trabajador por día y su importe (pago a la trabajadora y cobro al cliente)")
    List<DailyKmQuery.DayKm> kmDaily(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                     @RequestParam(required = false) UUID workerId) {
        return dailyKm.daily(from, to, workerId);
    }

    /**
     * @param settled true: cifras de una liquidación; false: cálculo provisional con las tarifas vigentes
     */
    record PartyResponse(boolean settled, UUID settlementId, SettlementStatus settlementStatus,
                         SettlementController.LineResponse line) {

        static PartyResponse from(PartyBilling p) {
            return p == null ? null : new PartyResponse(p.settled(), p.settlementId(), p.settlementStatus(),
                SettlementController.LineResponse.from(p.line()));
        }
    }

    record ServiceBillingResponse(UUID serviceId, boolean completed, PartyResponse client, PartyResponse worker,
                                  BigDecimal margin) {
    }

    @GetMapping("/billing/services/{serviceId}")
    @Operation(summary = "Detalle del cálculo de un servicio: cobro al cliente y pago al trabajador, por separado")
    ServiceBillingResponse service(@PathVariable UUID serviceId) {
        var b = billing.forService(serviceId);
        return new ServiceBillingResponse(b.serviceId(), b.completed(), PartyResponse.from(b.client()),
            PartyResponse.from(b.worker()), b.margin());
    }

    @GetMapping("/reports/finance")
    @Operation(summary = "Ingresos, km y rentabilidad por mes, trabajador y servicio (máximo un año)")
    FinanceReport report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.report(from, to);
    }

    @GetMapping("/reports/finance.csv")
    @Operation(summary = "Informe económico en CSV para Excel")
    org.springframework.http.ResponseEntity<byte[]> reportCsv(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        byte[] body = com.somoscuidadores.pv.billing.application.usecase.FinanceCsv.write(reports.report(from, to))
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return org.springframework.http.ResponseEntity.ok()
            .contentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
            .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, org.springframework.http.ContentDisposition
                .attachment().filename("economico-" + from + "-" + to + ".csv").build().toString())
            .body(body);
    }
}
