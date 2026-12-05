package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementDetail;
import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Payment;
import com.somoscuidadores.pv.billing.domain.model.Settlement;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * CSV que Excel en español abre directamente: separador ';', decimales con coma y UTF-8 con BOM. Los textos que
 * empiezan por =, +, - o @ se neutralizan para que Excel no los ejecute como fórmulas.
 */
final class SettlementCsv {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private SettlementCsv() {
    }

    static String write(SettlementDetail d) {
        Settlement s = d.settlement();
        StringBuilder out = new StringBuilder("﻿");
        row(out, s.party() == Party.TRABAJADOR ? "Liquidación de trabajador" : "Relación de cobro a cliente",
            d.partyName());
        row(out, "Periodo", s.periodFrom().format(DAY) + " - " + s.periodTo().format(DAY));
        row(out, "Estado", s.status().name());
        row(out, "Aviso", "Cálculo interno para revisión: no es una nómina ni una factura.");
        out.append("\r\n");
        row(out, "Fecha", "Servicio", "Horas", "Horas fin de semana/festivo", "€/hora lunes-viernes",
            "€/hora fin de semana/festivo", "Coste del tiempo", "Km", "€/km", "Coste del desplazamiento", "Total",
            "Incidencias");
        for (SettlementLine l : d.lines()) {
            row(out, l.serviceStart().atZone(BusinessTime.ZONE).format(DAY_TIME), l.label(), hours(l.minutes()),
                hours(l.weekendMinutes()), num(l.hourlyAmount()), num(l.weekendHourlyAmount()), num(l.timeAmount()),
                num(l.km()), num(l.perKmAmount()), num(l.kmAmount()), num(l.total()), String.join(" | ", l.issues()));
        }
        out.append("\r\n");
        for (Adjustment a : d.adjustments()) {
            row(out, "Ajuste", a.reason(), "", "", "", "", "", "", "", "", num(a.amount()), "");
        }
        row(out, "Total servicios", num(s.linesTotal()));
        row(out, "Total ajustes", num(s.adjustmentsTotal()));
        row(out, "TOTAL", num(s.total()));
        if (!d.payments().isEmpty()) {
            out.append("\r\n");
            for (Payment p : d.payments()) {
                row(out, s.party() == Party.CLIENTE ? "Cobro" : "Pago", p.paidOn().format(DAY), p.method().name(),
                    p.reference() == null ? "" : p.reference(), num(p.amount()));
            }
            row(out, "Pagado", num(s.paidTotal()));
            row(out, "Pendiente", num(s.outstanding()));
        }
        return out.toString();
    }

    /** Minutos en horas con dos decimales (90 → 1,50). */
    private static String hours(int minutes) {
        return num(java.math.BigDecimal.valueOf(minutes).divide(java.math.BigDecimal.valueOf(60), 2,
            java.math.RoundingMode.HALF_UP));
    }

    private static void row(StringBuilder out, String... cells) {
        out.append(String.join(";", List.of(cells).stream().map(SettlementCsv::cell).toList())).append("\r\n");
    }

    private static String cell(String v) {
        if (v == null) {
            return "";
        }
        String c = v;
        if (!c.isEmpty() && "=+-@".indexOf(c.charAt(0)) >= 0 && !c.matches("-?[0-9]+(,[0-9]+)?")) {
            c = "'" + c;
        }
        if (c.contains(";") || c.contains("\"") || c.contains("\n") || c.contains("\r")) {
            c = "\"" + c.replace("\"", "\"\"") + "\"";
        }
        return c;
    }

    private static String num(BigDecimal v) {
        return v == null ? "" : v.toPlainString().replace('.', ',');
    }
}
