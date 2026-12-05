package com.somoscuidadores.pv.billing.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Un servicio dentro de una liquidación, con la instantánea de minutos, km y tarifa aplicada. {@code issues}: motivos
 * por los que aún no se puede aprobar (sin tarifa, km por revisar); vacío si está lista.
 */
public record SettlementLine(UUID id, UUID settlementId, Party party, UUID serviceId, UUID assignmentId,
                             Instant serviceStart, String label, int minutes, int weekendMinutes, int nightMinutes,
                             int holidayMinutes, UUID rateId, BigDecimal hourlyAmount,
                             BigDecimal weekendHourlyAmount, BigDecimal perKmAmount, BigDecimal nightPct,
                             BigDecimal holidayPct, BigDecimal baseAmount, BigDecimal supplementAmount,
                             BigDecimal km, BigDecimal kmAmount, BigDecimal total, List<String> issues) {

    public SettlementLine {
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    public boolean hasIssues() {
        return !issues.isEmpty();
    }

    /** Coste del tiempo trabajado (horas × precio, con suplementos). */
    public BigDecimal timeAmount() {
        return baseAmount.add(supplementAmount);
    }

    public static SettlementLine priced(UUID settlementId, Party party, UUID serviceId, UUID assignmentId,
                                        Instant serviceStart, String label, Rate rate, Pricing.Amounts a,
                                        List<String> issues) {
        return new SettlementLine(UUID.randomUUID(), settlementId, party, serviceId, assignmentId, serviceStart, label,
            a.minutes(), a.weekendMinutes(), a.nightMinutes(), a.holidayMinutes(), rate.id(), rate.hourlyAmount(),
            rate.weekendHourlyAmount(), rate.perKmAmount(),
            rate.nightPct(), rate.holidayPct(), a.baseAmount(), a.supplementAmount(), a.km(), a.kmAmount(), a.total(),
            issues);
    }

    /** Sin tarifa aplicable: importe 0 y una incidencia que impide aprobar. */
    public static SettlementLine withoutRate(UUID settlementId, Party party, UUID serviceId, UUID assignmentId,
                                             Instant serviceStart, String label, int minutes, BigDecimal km,
                                             List<String> issues) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        return new SettlementLine(UUID.randomUUID(), settlementId, party, serviceId, assignmentId, serviceStart, label,
            minutes, 0, 0, 0, null, null, null, null, null, null, zero, zero, km, zero, zero, issues);
    }
}
