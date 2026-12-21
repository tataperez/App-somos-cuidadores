package com.somoscuidadores.pv.billing.infrastructure.rest;

import com.somoscuidadores.pv.billing.application.port.input.MonthlyControlUseCase;
import com.somoscuidadores.pv.billing.application.port.input.MonthlyControlUseCase.ControlQuery;
import com.somoscuidadores.pv.billing.application.port.input.MonthlyControlUseCase.ControlReport;
import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Control mensual de servicios. La parte operativa (servicios, horas, km, casas) la ve quien gestiona servicios;
 * el importe facturable, solo quien gestiona liquidaciones.
 */
@RestController
@RequestMapping("/api/v1/reports/control")
@PreAuthorize("hasAuthority('SERVICIOS_GESTIONAR')")
@Tag(name = "Control mensual", description = "Servicios, horas, km, casas e importe facturable con filtros")
class ControlReportController {

    private final MonthlyControlUseCase control;

    ControlReportController(MonthlyControlUseCase control) {
        this.control = control;
    }

    @GetMapping
    @Operation(summary = "Control de un periodo con filtros por cliente, trabajador y grupo de servicio")
    ControlReport report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         @RequestParam(required = false) UUID clientId,
                         @RequestParam(required = false) UUID workerId,
                         @RequestParam(required = false) ServiceCategory category,
                         Authentication auth) {
        boolean money = auth.getAuthorities().stream()
            .anyMatch(a -> "LIQUIDACIONES_GESTIONAR".equals(a.getAuthority()));
        return control.control(new ControlQuery(from, to, clientId, workerId, category), money);
    }
}
