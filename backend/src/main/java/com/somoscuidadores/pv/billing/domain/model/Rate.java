package com.somoscuidadores.pv.billing.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Tarifa de cliente o de trabajador. {@code partyId} nulo = general; {@code serviceTypeId} nulo = todos los tipos.
 * Para un servicio se usa la tarifa vigente ese día más específica (ver {@link #specificity()}).
 */
public record Rate(UUID id, Party party, UUID partyId, UUID serviceTypeId, BigDecimal hourlyAmount,
                   BigDecimal weekendHourlyAmount, BigDecimal perKmAmount, BigDecimal nightPct, BigDecimal holidayPct, LocalDate validFrom,
                   LocalDate validTo, long version) {

    public Rate {
        Objects.requireNonNull(id);
        Objects.requireNonNull(party);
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
        return new Rate(UUID.randomUUID(), party, partyId, serviceTypeId, hourly, weekendHourly, perKm, nightPct,
            holidayPct, from, to, 0);
    }

    public Rate withValues(BigDecimal hourly, BigDecimal weekendHourly, BigDecimal perKm, BigDecimal night,
                           BigDecimal holiday, LocalDate from, LocalDate to) {
        return new Rate(id, party, partyId, serviceTypeId, hourly, weekendHourly, perKm, night, holiday, from, to,
            version);
    }

    public boolean validOn(LocalDate day) {
        return !day.isBefore(validFrom) && (validTo == null || !day.isAfter(validTo));
    }

    /** Aplica a este cliente/trabajador y tipo (las generales aplican a todos). */
    public boolean appliesTo(UUID party, UUID type) {
        return (partyId == null || partyId.equals(party)) && (serviceTypeId == null || serviceTypeId.equals(type));
    }

    /** 3: persona y tipo · 2: persona · 1: tipo · 0: general. */
    public int specificity() {
        return (partyId != null ? 2 : 0) + (serviceTypeId != null ? 1 : 0);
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
