package com.somoscuidadores.pv.billing.domain.model;

import com.somoscuidadores.pv.billing.domain.exception.SettlementStateException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Liquidación de un trabajador (lo que se le paga) o relación de cobro de un cliente, para un periodo.
 * <pre>
 *   BORRADOR ──aprobar──▶ APROBADA ──marcar pagada──▶ PAGADA
 *      │                     │
 *      └──────anular─────────┴──▶ ANULADA   (libera los servicios para otra liquidación)
 * </pre>
 * En BORRADOR se puede recalcular y añadir ajustes; al aprobar, las cifras quedan fijadas (instantánea).
 * No es una nómina ni una factura legal: calcula importes para su revisión.
 */
public record Settlement(UUID id, Party party, UUID partyId, LocalDate periodFrom, LocalDate periodTo,
                         SettlementStatus status, BigDecimal linesTotal, BigDecimal adjustmentsTotal,
                         BigDecimal total, UUID createdBy, Instant createdAt, UUID approvedBy, Instant approvedAt,
                         Instant paidAt, Instant cancelledAt, String cancelReason, long version) {

    public static final int MAX_PERIOD_DAYS = 93;

    public Settlement {
        Objects.requireNonNull(id);
        Objects.requireNonNull(party);
        Objects.requireNonNull(status);
    }

    public static Settlement draft(Party party, UUID partyId, LocalDate from, LocalDate to, UUID by, Instant now) {
        if (partyId == null) {
            throw new InvalidInputException("campo-obligatorio",
                party == Party.CLIENTE ? "Elige el cliente." : "Elige el trabajador.");
        }
        if (from == null || to == null || to.isBefore(from)) {
            throw new InvalidInputException("periodo-invalido", "Indica un periodo válido (desde ≤ hasta).");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_PERIOD_DAYS) {
            throw new InvalidInputException("periodo-invalido", "El periodo no puede superar " + MAX_PERIOD_DAYS
                + " días.");
        }
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        return new Settlement(UUID.randomUUID(), party, partyId, from, to, SettlementStatus.BORRADOR, zero, zero, zero,
            by, now, null, null, null, null, null, 0);
    }

    public Settlement withTotals(List<SettlementLine> lines, List<Adjustment> adjustments) {
        BigDecimal l = lines.stream().map(SettlementLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal a = adjustments.stream().map(Adjustment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Settlement(id, party, partyId, periodFrom, periodTo, status, Pricing.money(l), Pricing.money(a),
            Pricing.money(l.add(a)), createdBy, createdAt, approvedBy, approvedAt, paidAt, cancelledAt, cancelReason,
            version);
    }

    public void requireDraft() {
        if (status != SettlementStatus.BORRADOR) {
            throw new SettlementStateException("Solo se puede cambiar una liquidación en borrador.");
        }
    }

    public Settlement approve(List<SettlementLine> lines, UUID by, Instant now) {
        requireDraft();
        if (lines.isEmpty()) {
            throw new SettlementStateException("La liquidación no tiene servicios.");
        }
        long withIssues = lines.stream().filter(SettlementLine::hasIssues).count();
        if (withIssues > 0) {
            throw new SettlementStateException("Hay " + withIssues + (withIssues == 1 ? " servicio" : " servicios")
                + " con incidencias (sin tarifa o km por revisar). Resuélvelas y recalcula antes de aprobar.");
        }
        return new Settlement(id, party, partyId, periodFrom, periodTo, SettlementStatus.APROBADA, linesTotal,
            adjustmentsTotal, total, createdBy, createdAt, by, now, null, null, null, version);
    }

    public Settlement markPaid(Instant now) {
        if (status != SettlementStatus.APROBADA) {
            throw new SettlementStateException("Solo se puede marcar como pagada una liquidación aprobada.");
        }
        return new Settlement(id, party, partyId, periodFrom, periodTo, SettlementStatus.PAGADA, linesTotal,
            adjustmentsTotal, total, createdBy, createdAt, approvedBy, approvedAt, now, null, null, version);
    }

    public Settlement cancel(String reason, Instant now) {
        if (status == SettlementStatus.PAGADA || status == SettlementStatus.ANULADA) {
            throw new SettlementStateException("Una liquidación pagada o anulada no se puede anular.");
        }
        return new Settlement(id, party, partyId, periodFrom, periodTo, SettlementStatus.ANULADA, linesTotal,
            adjustmentsTotal, total, createdBy, createdAt, approvedBy, approvedAt, paidAt, now,
            Fields.required(reason, "El motivo", 500), version);
    }
}
