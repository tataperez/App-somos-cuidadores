package com.somoscuidadores.pv.billing.domain.model;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Cálculo de importes (puro). Reglas (opciones recomendadas, revisables):
 * <ul>
 *   <li><b>Cliente</b>: se cobran las horas <b>programadas</b> (lo contratado).</li>
 *   <li><b>Trabajador</b>: se pagan las horas <b>reales</b>, redondeadas al cuarto de hora más próximo.</li>
 *   <li>Suplementos sobre el precio por hora: % nocturno por los minutos entre las 22:00 y las 06:00, y % festivo por
 *       los minutos en domingo o festivo (Europe/Madrid). Si coinciden, se suman.</li>
 *   <li>Km: km que cuentan × precio por km. Todos los importes se redondean a céntimos (mitad hacia arriba).</li>
 * </ul>
 * Los minutos se recorren como instantes reales, así que los cambios de hora cuentan la duración real.
 */
public final class Pricing {

    public static final int ROUNDING_MINUTES = 15;
    private static final BigDecimal SIXTY = BigDecimal.valueOf(60);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private Pricing() {
    }

    public record Amounts(int minutes, int nightMinutes, int holidayMinutes, BigDecimal baseAmount,
                          BigDecimal supplementAmount, BigDecimal km, BigDecimal kmAmount, BigDecimal total) {
    }

    public static int clientMinutes(Instant scheduledStart, Instant scheduledEnd) {
        return (int) Duration.between(scheduledStart, scheduledEnd).toMinutes();
    }

    /** Minutos reales redondeados al cuarto de hora más próximo (7 min → 0; 8 min → 15). */
    public static int workerMinutes(Instant actualStart, Instant actualEnd) {
        long m = Duration.between(actualStart, actualEnd).toMinutes();
        return (int) ((m + ROUNDING_MINUTES / 2) / ROUNDING_MINUTES * ROUNDING_MINUTES);
    }

    /** Tarifa vigente ese día más específica para esa persona y tipo de servicio. */
    public static Optional<Rate> resolve(List<Rate> rates, UUID partyId, UUID serviceTypeId, LocalDate day) {
        return rates.stream()
            .filter(r -> r.validOn(day) && r.appliesTo(partyId, serviceTypeId))
            .max(Comparator.comparingInt(Rate::specificity));
    }

    /**
     * @param start   inicio del tramo en el que se miran los suplementos (programado o real)
     * @param minutes minutos que se cobran o pagan
     */
    public static Amounts price(Instant start, Instant end, int minutes, Rate rate, BigDecimal km,
                                Set<LocalDate> holidays) {
        int night = 0;
        int holiday = 0;
        for (Instant t = start; t.isBefore(end); t = t.plusSeconds(60)) {
            ZonedDateTime z = t.atZone(BusinessTime.ZONE);
            if (z.getHour() >= 22 || z.getHour() < 6) {
                night++;
            }
            if (z.getDayOfWeek() == DayOfWeek.SUNDAY || holidays.contains(z.toLocalDate())) {
                holiday++;
            }
        }
        // Con el redondeo los minutos pagados pueden ser menos que los reales: el suplemento no los supera
        night = Math.min(night, minutes);
        holiday = Math.min(holiday, minutes);
        BigDecimal hourly = rate.hourlyAmount();
        BigDecimal base = money(hourly.multiply(BigDecimal.valueOf(minutes)).divide(SIXTY, 10, RoundingMode.HALF_UP));
        BigDecimal supplement = money(hourly
            .multiply(rate.nightPct().multiply(BigDecimal.valueOf(night))
                .add(rate.holidayPct().multiply(BigDecimal.valueOf(holiday))))
            .divide(HUNDRED.multiply(SIXTY), 10, RoundingMode.HALF_UP));
        BigDecimal k = km == null ? BigDecimal.ZERO.setScale(2) : km.setScale(2, RoundingMode.HALF_UP);
        BigDecimal kmAmount = money(k.multiply(rate.perKmAmount()));
        return new Amounts(minutes, night, holiday, base, supplement, k, kmAmount, base.add(supplement).add(kmAmount));
    }

    public static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
