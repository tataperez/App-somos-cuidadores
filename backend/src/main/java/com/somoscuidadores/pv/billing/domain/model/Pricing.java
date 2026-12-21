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
 * Cálculo de importes (puro). {@code TOTAL = HORAS TRABAJADAS × PRECIO HORA + KM × PRECIO KM}, por separado para el
 * cliente y para el trabajador, cada uno con sus tarifas. Reglas (opciones recomendadas, revisables):
 * <ul>
 *   <li>Horas: las <b>reales</b> del servicio (entrada y salida), redondeadas al cuarto de hora más próximo, para
 *       cliente y trabajador.</li>
 *   <li>Precio por hora según el día (Europe/Madrid): de lunes a viernes el precio general; <b>sábados, domingos y
 *       festivos</b> el precio de fin de semana de la tarifa. Un servicio que cruza la medianoche cobra cada tramo a su
 *       precio. Sin precio de fin de semana, se aplica el general más el % de domingo/festivo (Fase 8).</li>
 *   <li>% nocturno (22:00–06:00) sobre el precio de cada minuto, si la tarifa lo tiene (0 por defecto).</li>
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

    /**
     * @param minutes        minutos cobrados o pagados (reales redondeados)
     * @param weekendMinutes de ellos, en sábado, domingo o festivo al precio de fin de semana
     * @param baseAmount     coste del tiempo sin suplementos
     */
    public record Amounts(int minutes, int weekendMinutes, int nightMinutes, int holidayMinutes, BigDecimal baseAmount,
                          BigDecimal supplementAmount, BigDecimal km, BigDecimal kmAmount, BigDecimal total) {

        /** Coste del tiempo trabajado (horas × precio, con suplementos). */
        public BigDecimal timeAmount() {
            return baseAmount.add(supplementAmount);
        }
    }

    /** Minutos reales redondeados al cuarto de hora más próximo (7 min → 0; 8 min → 15). */
    public static int billableMinutes(Instant actualStart, Instant actualEnd) {
        long m = Duration.between(actualStart, actualEnd).toMinutes();
        return (int) ((m + ROUNDING_MINUTES / 2) / ROUNDING_MINUTES * ROUNDING_MINUTES);
    }

    /** Sábado, domingo o festivo. */
    public static boolean weekendOrHoliday(LocalDate day, Set<LocalDate> holidays) {
        DayOfWeek d = day.getDayOfWeek();
        return d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY || holidays.contains(day);
    }

    /** Tarifa vigente ese día más específica para esa persona y tipo de servicio (sin grupo). */
    public static Optional<Rate> resolve(List<Rate> rates, UUID partyId, UUID serviceTypeId, LocalDate day) {
        return resolve(rates, partyId, serviceTypeId, null, day);
    }

    /** Tarifa vigente ese día más específica para esa persona, tipo de servicio y grupo (casas, traslados...). */
    public static Optional<Rate> resolve(List<Rate> rates, UUID partyId, UUID serviceTypeId,
                                         com.somoscuidadores.pv.shared.domain.model.ServiceCategory category,
                                         LocalDate day) {
        return rates.stream()
            .filter(r -> r.validOn(day) && r.appliesTo(partyId, serviceTypeId, category))
            .max(Comparator.comparingInt(Rate::specificity));
    }

    /**
     * @param start   inicio real del servicio
     * @param end     fin real del servicio
     * @param minutes minutos que se cobran o pagan ({@link #billableMinutes})
     */
    public static Amounts price(Instant start, Instant end, int minutes, Rate rate, BigDecimal km,
                                Set<LocalDate> holidays) {
        boolean weekendRate = rate.weekendHourlyAmount() != null;
        int weekend = 0;
        int night = 0;
        int nightWeekend = 0;
        int holiday = 0; // domingo o festivo, solo para el % de festivo cuando no hay precio de fin de semana
        for (Instant t = start; t.isBefore(end); t = t.plusSeconds(60)) {
            ZonedDateTime z = t.atZone(BusinessTime.ZONE);
            boolean isNight = z.getHour() >= 22 || z.getHour() < 6;
            if (weekendRate && weekendOrHoliday(z.toLocalDate(), holidays)) {
                weekend++;
                if (isNight) {
                    nightWeekend++;
                }
            } else if (isNight) {
                night++;
            }
            if (z.getDayOfWeek() == DayOfWeek.SUNDAY || holidays.contains(z.toLocalDate())) {
                holiday++;
            }
        }
        // El redondeo al cuarto de hora se reparte en proporción a lo trabajado en cada tramo: un servicio entero en
        // fin de semana se cobra entero a ese precio aunque se redondee hacia arriba
        int real = (int) Math.max(0, Duration.between(start, end).toMinutes());
        weekend = share(weekend, minutes, real);
        int weekday = minutes - weekend;
        night = Math.min(share(night, minutes, real), weekday);
        nightWeekend = Math.min(share(nightWeekend, minutes, real), weekend);
        holiday = weekendRate ? 0 : share(holiday, minutes, real);

        BigDecimal hourly = rate.hourlyAmount();
        BigDecimal weekendHourly = weekendRate ? rate.weekendHourlyAmount() : hourly;
        BigDecimal base = money(hourly.multiply(BigDecimal.valueOf(weekday))
            .add(weekendHourly.multiply(BigDecimal.valueOf(weekend)))
            .divide(SIXTY, 10, RoundingMode.HALF_UP));
        BigDecimal nightBase = hourly.multiply(BigDecimal.valueOf(night))
            .add(weekendHourly.multiply(BigDecimal.valueOf(nightWeekend)));
        BigDecimal supplement = money(rate.nightPct().multiply(nightBase)
            .add(rate.holidayPct().multiply(hourly).multiply(BigDecimal.valueOf(holiday)))
            .divide(HUNDRED.multiply(SIXTY), 10, RoundingMode.HALF_UP));
        BigDecimal k = km == null ? BigDecimal.ZERO.setScale(2) : km.setScale(2, RoundingMode.HALF_UP);
        BigDecimal kmAmount = money(k.multiply(rate.perKmAmount()));
        return new Amounts(minutes, weekend, night + nightWeekend, holiday, base, supplement, k, kmAmount,
            base.add(supplement).add(kmAmount));
    }

    /** Parte de los minutos cobrados que corresponde a {@code part} de {@code real} minutos trabajados. */
    private static int share(int part, int minutes, int real) {
        if (real <= 0 || part <= 0) {
            return 0;
        }
        return (int) Math.min(minutes, Math.round((double) part * minutes / real));
    }

    public static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
