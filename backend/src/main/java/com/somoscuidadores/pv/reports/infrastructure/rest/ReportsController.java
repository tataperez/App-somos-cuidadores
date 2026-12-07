package com.somoscuidadores.pv.reports.infrastructure.rest;

import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ActivityReport;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.Dashboard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Panel de inicio e informe de actividad de la oficina (las cifras económicas, solo con LIQUIDACIONES_GESTIONAR). */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAuthority('SERVICIOS_GESTIONAR')")
@Tag(name = "Panel e informes", description = "Indicadores de la oficina e informe de actividad")
class ReportsController {

    private final DashboardUseCase dashboard;
    private final ActivityReportUseCase activity;

    ReportsController(DashboardUseCase dashboard, ActivityReportUseCase activity) {
        this.dashboard = dashboard;
        this.activity = activity;
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Resumen del panel: hoy, próximos 7 días, pendientes de revisar, mes en curso y carga")
    Dashboard dashboard(Authentication auth) {
        boolean money = auth.getAuthorities().stream().anyMatch(a -> "LIQUIDACIONES_GESTIONAR".equals(a.getAuthority()));
        return dashboard.dashboard(money);
    }

    @GetMapping("/reports/activity")
    @Operation(summary = "Informe de actividad: servicios, horas, puntualidad, propuestas, por día, tipo, trabajador y cliente")
    ActivityReport activity(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return activity.report(from, to);
    }

    @GetMapping("/reports/activity.csv")
    @Operation(summary = "Informe de actividad en CSV para Excel")
    ResponseEntity<byte[]> activityCsv(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return csv(activity.csv(from, to), "actividad-" + from + "-" + to + ".csv");
    }

    static ResponseEntity<byte[]> csv(String content, String filename) {
        return ResponseEntity.ok()
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
            .body(content.getBytes(StandardCharsets.UTF_8));
    }
}
