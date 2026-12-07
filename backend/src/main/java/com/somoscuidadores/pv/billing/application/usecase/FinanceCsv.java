package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase.FinanceReport;
import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase.MonthRow;
import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase.ServiceRow;
import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase.Totals;
import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase.WorkerRow;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Informe económico en CSV para Excel: separador ';', decimales con coma, UTF-8 con BOM, fórmulas neutralizadas. */
public final class FinanceCsv {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String NL = "\r\n";

    private FinanceCsv() {
    }

    public static String write(FinanceReport r) {
        StringBuilder out = new StringBuilder("﻿");
        Totals t = r.totals();
        row(out, "Informe económico", r.from().format(DAY) + " - " + r.to().format(DAY));
        row(out, "Aviso", "Cálculo interno: no es una factura ni una nómina. Servicios sin liquidar con importe provisional.");
        out.append(NL);
        row(out, "Servicios realizados", String.valueOf(t.services()));
        row(out, "Ingresos (cobro a clientes)", num(t.income()));
        row(out, "  de tiempo", num(t.timeIncome()));
        row(out, "  de km", num(t.kmIncome()));
        row(out, "Coste (pago a trabajadores)", num(t.cost()));
        row(out, "Rentabilidad", num(t.margin()));
        row(out, "Km cobrados a clientes", num(t.clientKm()));
        row(out, "Km pagados a trabajadores", num(t.workerKm()));
        row(out, "Cobrado en el periodo", num(t.collected()));
        row(out, "Pagado a trabajadores en el periodo", num(t.paidOut()));
        row(out, "Pendiente de cobro hoy", num(t.receivable()));
        out.append(NL);
        row(out, "Mes", "Servicios", "Horas", "Ingresos", "Coste", "Rentabilidad", "Km", "Cobrado");
        for (MonthRow m : r.months()) {
            row(out, m.month(), String.valueOf(m.services()), hours(m.clientMinutes()), num(m.income()), num(m.cost()),
                num(m.margin()), num(m.clientKm()), num(m.collected()));
        }
        out.append(NL);
        row(out, "Trabajador", "Servicios", "Horas", "Ingresos", "Coste", "Rentabilidad", "Km");
        for (WorkerRow w : r.workers()) {
            row(out, w.workerName(), String.valueOf(w.services()), hours(w.workerMinutes()), num(w.income()),
                num(w.cost()), num(w.margin()), num(w.workerKm()));
        }
        out.append(NL);
        row(out, "Fecha", "Servicio", "Persona atendida", "Cliente", "Trabajador", "Horas", "Km", "Ingresos", "Coste",
            "Rentabilidad", "Provisional");
        for (ServiceRow s : r.services()) {
            row(out, s.start().atZone(BusinessTime.ZONE).format(DAY), s.typeName(), s.recipientName(), s.clientName(),
                s.workerName(), hours(s.clientMinutes()), num(s.clientKm()), num(s.income()), num(s.cost()),
                num(s.margin()), s.provisional() ? "Sí" : "No");
        }
        return out.toString();
    }

    private static String hours(int minutes) {
        return num(BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
    }

    private static String num(BigDecimal v) {
        return v == null ? "" : v.toPlainString().replace('.', ',');
    }

    private static void row(StringBuilder out, String... cells) {
        out.append(String.join(";", List.of(cells).stream().map(FinanceCsv::cell).toList())).append(NL);
    }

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
