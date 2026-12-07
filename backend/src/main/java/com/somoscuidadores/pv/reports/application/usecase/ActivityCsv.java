package com.somoscuidadores.pv.reports.application.usecase;

import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ActivityReport;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ClientRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.DayRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ReasonRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.Totals;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.TypeRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.WorkerRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Informe de actividad en CSV para Excel: separador ';', decimales con coma, UTF-8 con BOM, fórmulas neutralizadas. */
final class ActivityCsv {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String NL = "\r\n";

    private ActivityCsv() {
    }

    static String write(ActivityReport r) {
        StringBuilder out = new StringBuilder("﻿");
        Totals t = r.totals();
        row(out, "Informe de actividad", r.from().format(DAY) + " - " + r.to().format(DAY));
        out.append(NL);
        row(out, "Servicios programados", String.valueOf(t.scheduled()));
        row(out, "Realizados", String.valueOf(t.done()));
        row(out, "Pendientes de realizar", String.valueOf(t.pending()));
        row(out, "Cancelados", String.valueOf(t.cancelled()));
        row(out, "Horas previstas (realizados)", hours(t.plannedMinutes()));
        row(out, "Horas reales (realizados)", hours(t.realMinutes()));
        row(out, "Con entrada fichada", String.valueOf(t.withCheckIn()));
        row(out, "Puntuales (≤ 10 min)", String.valueOf(t.punctual()));
        row(out, "Retraso medio (min)", t.avgDelayMinutes() == null ? "" : String.valueOf(t.avgDelayMinutes()));
        row(out, "Horas registradas por la oficina", String.valueOf(t.officeRecorded()));
        row(out, "Propuestas aceptadas", String.valueOf(t.offersAccepted()));
        row(out, "Propuestas rechazadas", String.valueOf(t.offersRejected()));
        row(out, "Tiempo medio hasta aceptar (min)", t.avgAcceptMinutes() == null ? "" : String.valueOf(t.avgAcceptMinutes()));
        out.append(NL);
        row(out, "Día", "Programados", "Realizados", "Cancelados", "Horas reales");
        for (DayRow d : r.days()) {
            row(out, d.day().format(DAY), String.valueOf(d.scheduled()), String.valueOf(d.done()),
                String.valueOf(d.cancelled()), hours(d.realMinutes()));
        }
        out.append(NL);
        row(out, "Trabajador", "Realizados", "Horas reales", "Con entrada fichada", "Puntuales",
            "Retraso medio (min)", "Propuestas aceptadas", "Propuestas rechazadas");
        for (WorkerRow w : r.workers()) {
            row(out, w.workerName(), String.valueOf(w.done()), hours(w.realMinutes()), String.valueOf(w.withCheckIn()),
                String.valueOf(w.punctual()), w.avgDelayMinutes() == null ? "" : String.valueOf(w.avgDelayMinutes()),
                String.valueOf(w.offersAccepted()), String.valueOf(w.offersRejected()));
        }
        out.append(NL);
        row(out, "Tipo de servicio", "Realizados", "Horas reales", "Cancelados");
        for (TypeRow ty : r.types()) {
            row(out, ty.typeName(), String.valueOf(ty.done()), hours(ty.realMinutes()), String.valueOf(ty.cancelled()));
        }
        out.append(NL);
        row(out, "Cliente", "Realizados", "Horas reales", "Cancelados");
        for (ClientRow c : r.clients()) {
            row(out, c.clientName(), String.valueOf(c.done()), hours(c.realMinutes()), String.valueOf(c.cancelled()));
        }
        out.append(NL);
        row(out, "Motivo de cancelación", "Servicios");
        for (ReasonRow m : r.cancelReasons()) {
            row(out, m.reason(), String.valueOf(m.count()));
        }
        return out.toString();
    }

    private static String hours(int minutes) {
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP).toPlainString()
            .replace('.', ',');
    }

    private static void row(StringBuilder out, String... cells) {
        out.append(String.join(";", List.of(cells).stream().map(ActivityCsv::cell).toList())).append(NL);
    }

    /** Comillas si hace falta y sin fórmulas (un texto que empieza por = + - @ se escapa). */
    private static String cell(String v) {
        String s = v == null ? "" : v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(,\\d+)?")) {
            s = "'" + s;
        }
        if (s.contains(";") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
