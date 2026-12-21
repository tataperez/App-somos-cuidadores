package com.somoscuidadores.pv.billing.domain.model;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Tarifa de cliente o de trabajador. {@code partyId} nulo = general; {@code serviceTypeId} y {@code serviceCategory}
 * nulos = todos los tipos (un grupo, casas o traslados, aplica a todos los tipos de ese grupo).
 * Para un servicio se usa la tarifa vigente ese día más específica (ver {@link #specificity()}).
 */
public record Rate(UUID id, Party party, UUID partyId, UUID serviceTypeId, ServiceCategory serviceCategory,
                   BigDecimal hourlyAmount,
                   BigDecimal weekendHourlyAmount, BigDecimal perKmAmount, BigDecimal nightPct, BigDecimal holidayPct, LocalDate validFrom,
                   LocalDate validTo, long version) {

    public Rate {
        Objects.requireNonNull(id);
        Objects.requireNonNull(party);
        if (serviceTypeId != null && serviceCategory != null) {
            throw new InvalidInputException("ambito-invalido",
                "Elige un tipo de servicio concreto o un grupo de servicios, no los dos.");
        }
        if (validFrom == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica desde cuándo es válida la tarifa.");
        }
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw new InvalidInputException("vigencia-invalida", "La fecha final no puede ser anterior a la inicial.");
        }
        hourlyAmount = amount(hourlyAmount, "El precio por hora", new BigDecimal("1000"), 2);
        weekendHourlyAmount = weekendHourlyAmount == null ? null
            : amount(weekendHourlyAmount, "El precio por hora de fin de semana", new BigDecimal("1000"), 2);
        perKmAmount = amount(perKmAmount, "El precio por km", BigDecimal.TEN, 3);
        nightPct = amount(nightPct == null ? BigDecimal.ZERO : nightPct, "El suplemento nocturno",
            new BigDecimal("200"), 2);
        holidayPct = amount(holidayPct == null ? BigDecimal.ZERO : holidayPct, "El suplemento de festivos",
            new BigDecimal("200"), 2);
    }

    /**
     * @param weekendHourly precio por hora de sábados, domingos y festivos (nulo = el general más el % de festivo)
     */
    public static Rate create(Party party, UUID partyId, UUID serviceTypeId, BigDecimal hourly,
                              BigDecimal weekendHourly, BigDecimal perKm, BigDecimal nightPct, BigDecimal holidayPct,
                              LocalDate from, LocalDate to) {
        return create(party, partyId, serviceTypeId, null, hourly, weekendHourly, perKm, nightPct, holidayPct, from, to);
    }

    public static Rate create(Party party, UUID partyId, UUID serviceTypeId, ServiceCategory category,
                              BigDecimal hourly, BigDecimal weekendHourly, BigDecimal perKm, BigDecimal nightPct,
                              BigDecimal holidayPct, LocalDate from, LocalDate to) {
        return new Rate(UUID.randomUUID(), party, partyId, serviceTypeId, category, hourly, weekendHourly, perKm, nightPct,
            holidayPct, from, to, 0);
    }

    public Rate withValues(BigDecimal hourly, BigDecimal weekendHourly, BigDecimal perKm, BigDecimal night,
                           BigDecimal holiday, LocalDate from, LocalDate to) {
        return new Rate(id, party, partyId, serviceTypeId, serviceCategory, hourly, weekendHourly, perKm, night, holiday,
            from, to,
            version);
    }

    public boolean validOn(LocalDate day) {
        return !day.isBefore(validFrom) && (validTo == null || !day.isAfter(validTo));
    }

    /** Aplica a este cliente/trabajador, tipo y grupo (las generales aplican a todos). */
    public boolean appliesTo(UUID party, UUID type, ServiceCategory category) {
        return (partyId == null || partyId.equals(party)) && (serviceTypeId == null || serviceTypeId.equals(type))
            && (serviceCategory == null || serviceCategory == category);
    }

    /** Persona y tipo (6) › persona y grupo (5) › persona (4) › tipo (2) › grupo (1) › general (0). */
    public int specificity() {
        return (partyId != null ? 4 : 0) + (serviceTypeId != null ? 2 : serviceCategory != null ? 1 : 0);
    }

    /** Mismos importes (para saber si un cambio afecta a lo que se cobra o se paga). */
    public boolean samePrices(Rate o) {
        return hourlyAmount.compareTo(o.hourlyAmount) == 0 && perKmAmount.compareTo(o.perKmAmount) == 0
            && nightPct.compareTo(o.nightPct) == 0 && holidayPct.compareTo(o.holidayPct) == 0
            && (weekendHourlyAmount == null ? o.weekendHourlyAmount == null
                : o.weekendHourlyAmount != null && weekendHourlyAmount.compareTo(o.weekendHourlyAmount) == 0);
    }

    private static BigDecimal amount(BigDecimal v, String label, BigDecimal max, int scale) {
        if (v == null) {
            throw new InvalidInputException("campo-obligatorio", label + " es obligatorio.");
        }
        if (v.signum() < 0 || v.compareTo(max) > 0) {
            throw new InvalidInputException("importe-invalido", label + " debe estar entre 0 y " + max + ".");
        }
        return v.setScale(scale, RoundingMode.HALF_UP);
    }
}
