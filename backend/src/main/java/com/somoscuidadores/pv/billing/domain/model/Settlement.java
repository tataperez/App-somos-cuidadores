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
 * Liquidación de un trabajador (lo que se le paga) o cobro a un cliente (lo que se le cobra) en un periodo.
 * <pre>
 *   BORRADOR → APROBADA → PAGADA          (y ANULADA desde BORRADOR o APROBADA sin pagos)
 * </pre>
 * En BORRADOR se puede recalcular y añadir ajustes; al aprobar, las cifras quedan fijadas (instantánea). Ya aprobada,
 * se registran los pagos (también parciales); pasa a PAGADA cuando lo pagado cubre el total.
 * No es una nómina ni una factura legal: calcula importes para su revisión.
 */
public record Settlement(UUID id, Party party, UUID partyId, LocalDate periodFrom, LocalDate periodTo,
                         SettlementStatus status, BigDecimal linesTotal, BigDecimal adjustmentsTotal,
                         BigDecimal total, BigDecimal paidTotal, UUID createdBy, Instant createdAt, UUID approvedBy,
                         Instant approvedAt, Instant paidAt, Instant cancelledAt, String cancelReason, long version) {

    public static final int MAX_PERIOD_DAYS = 93;

    public Settlement {
        Objects.requireNonNull(id);
        Objects.requireNonNull(party);
        Objects.requireNonNull(status);
        paidTotal = paidTotal == null ? BigDecimal.ZERO.setScale(2) : paidTotal;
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
            zero, by, now, null, null, null, null, null, 0);
    }

    /** Lo que falta por pagar (0 si ya está cubierto). */
    public BigDecimal outstanding() {
        BigDecimal o = total.subtract(paidTotal);
        return o.signum() < 0 ? BigDecimal.ZERO.setScale(2) : Pricing.money(o);
    }

    public Settlement withTotals(List<SettlementLine> lines, List<Adjustment> adjustments) {
        BigDecimal l = lines.stream().map(SettlementLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal a = adjustments.stream().map(Adjustment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Settlement(id, party, partyId, periodFrom, periodTo, status, Pricing.money(l), Pricing.money(a),
            Pricing.money(l.add(a)), paidTotal, createdBy, createdAt, approvedBy, approvedAt, paidAt, cancelledAt,
            cancelReason, version);
    }

    public void requireDraft() {
        if (status != SettlementStatus.BORRADOR) {
            throw new SettlementStateException("Solo se puede cambiar una liquidación en borrador.");
        }
    }

    public Settlement approve(List<SettlementLine> lines, UUID by, Instant now) {
        return approve(lines, false, by, now);
    }

    /**
     * @param manualAmount el importe final lo fijó la administración a mano: se confirma aunque el cálculo automático
     *                     tenga incidencias (sin tarifa o km por revisar), porque ya no depende de él
     */
    public Settlement approve(List<SettlementLine> lines, boolean manualAmount, UUID by, Instant now) {
        requireDraft();
        if (lines.isEmpty()) {
            throw new SettlementStateException("La liquidación no tiene servicios.");
        }
        long withIssues = lines.stream().filter(SettlementLine::hasIssues).count();
        if (withIssues > 0 && !manualAmount) {
            throw new SettlementStateException("Hay " + withIssues + (withIssues == 1 ? " servicio" : " servicios")
                + " con incidencias (sin tarifa o km por revisar). Resuélvelas y recalcula antes de aprobar.");
        }
        return new Settlement(id, party, partyId, periodFrom, periodTo, SettlementStatus.APROBADA, linesTotal,
            adjustmentsTotal, total, paidTotal, createdBy, createdAt, by, now, null, null, null, version);
    }

    /**
     * Registra un pago (parcial o total). No puede superar lo pendiente; al cubrirlo pasa a PAGADA.
     */
    public Settlement registerPayment(BigDecimal amount, Instant now) {
        if (status != SettlementStatus.APROBADA) {
            throw new SettlementStateException("Solo se pueden registrar pagos de una liquidación aprobada.");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidInputException("importe-invalido", "El importe del pago debe ser mayor que 0.");
        }
        BigDecimal paid = Pricing.money(amount);
        if (paid.compareTo(outstanding()) > 0) {
            throw new InvalidInputException("importe-supera-pendiente", "El pago (" + paid.toPlainString()
                + " €) supera lo pendiente (" + outstanding().toPlainString() + " €).");
        }
        BigDecimal newPaid = paidTotal.add(paid);
        boolean complete = newPaid.compareTo(total) >= 0;
        return new Settlement(id, party, partyId, periodFrom, periodTo,
            complete ? SettlementStatus.PAGADA : SettlementStatus.APROBADA, linesTotal, adjustmentsTotal, total,
            newPaid, createdBy, createdAt, approvedBy, approvedAt, complete ? now : null, null, null, version);
    }

    /** Liquidación aprobada con total 0 o negativo: se da por saldada sin pago. */
    public Settlement markPaid(Instant now) {
        if (status != SettlementStatus.APROBADA) {
            throw new SettlementStateException("Solo se puede marcar como pagada una liquidación aprobada.");
        }
        if (outstanding().signum() > 0) {
            throw new SettlementStateException("Quedan " + outstanding().toPlainString() + " € pendientes: registra el pago.");
        }
        return new Settlement(id, party, partyId, periodFrom, periodTo, SettlementStatus.PAGADA, linesTotal,
            adjustmentsTotal, total, paidTotal, createdBy, createdAt, approvedBy, approvedAt, now, null, null, version);
    }

    public Settlement cancel(String reason, Instant now) {
        if (status == SettlementStatus.PAGADA || status == SettlementStatus.ANULADA) {
            throw new SettlementStateException("Una liquidación pagada o anulada no se puede anular.");
        }
        if (paidTotal.signum() > 0) {
            throw new SettlementStateException("Tiene pagos registrados: no se puede anular.");
        }
        return new Settlement(id, party, partyId, periodFrom, periodTo, SettlementStatus.ANULADA, linesTotal,
            adjustmentsTotal, total, paidTotal, createdBy, createdAt, approvedBy, approvedAt, paidAt, now,
            Fields.required(reason, "El motivo", 500), version);
    }
}
