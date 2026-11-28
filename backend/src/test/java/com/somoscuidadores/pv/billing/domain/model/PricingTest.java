package com.somoscuidadores.pv.billing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.billing.domain.exception.SettlementStateException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PricingTest {

    static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    static final UUID WORKER = UUID.randomUUID();
    static final UUID TYPE = UUID.randomUUID();

    static Instant at(String day, String time) {
        return ZonedDateTime.of(LocalDate.parse(day), LocalTime.parse(time), MADRID).toInstant();
    }

    static Rate rate(String hourly, String perKm, String night, String holiday) {
        return Rate.create(Party.TRABAJADOR, null, null, new BigDecimal(hourly), new BigDecimal(perKm),
            new BigDecimal(night), new BigDecimal(holiday), LocalDate.parse("2026-01-01"), null);
    }

    @Test
    void planExample80HoursAt12AndThe350KmAt025Make1047Euros50() {
        Rate r = rate("12", "0.25", "0", "0");
        BigDecimal total = BigDecimal.ZERO;
        // 20 servicios de 4 h (lunes a viernes de diciembre de 2026): 10 con 20 km y 10 con 15 km = 350 km
        LocalDate day = LocalDate.parse("2026-12-01");
        int services = 0;
        while (services < 20) {
            if (day.getDayOfWeek().getValue() <= 5) {
                Instant s = at(day.toString(), "09:00");
                Instant e = at(day.toString(), "13:00");
                BigDecimal km = services % 2 == 0 ? new BigDecimal("20") : new BigDecimal("15");
                total = total.add(Pricing.price(s, e, Pricing.workerMinutes(s, e), r, km, Set.of()).total());
                services++;
            }
            day = day.plusDays(1);
        }
        assertThat(total).isEqualByComparingTo("1047.50");
    }

    @Test
    void workerMinutesAreRoundedToTheNearestQuarterOfAnHour() {
        Instant s = at("2026-12-01", "09:00");
        assertThat(Pricing.workerMinutes(s, s.plusSeconds(60 * 127))).isEqualTo(120); // 2 h 7 min
        assertThat(Pricing.workerMinutes(s, s.plusSeconds(60 * 128))).isEqualTo(135); // 2 h 8 min
        assertThat(Pricing.workerMinutes(s, s.plusSeconds(60 * 5))).isZero();
        assertThat(Pricing.clientMinutes(s, s.plusSeconds(60 * 127))).isEqualTo(127);
    }

    @Test
    void nightAndHolidaySupplementsAddUp() {
        // Sábado 5-dic-2026 de 20:00 a 02:00 del domingo; el 6 es domingo (y además Día de la Constitución)
        Rate r = rate("10", "0", "25", "50");
        Instant s = at("2026-12-05", "20:00");
        Instant e = at("2026-12-06", "02:00");
        Pricing.Amounts a = Pricing.price(s, e, 360, r, null, Set.of());
        assertThat(a.nightMinutes()).isEqualTo(240);    // 22:00–02:00
        assertThat(a.holidayMinutes()).isEqualTo(120);  // domingo 00:00–02:00
        assertThat(a.baseAmount()).isEqualByComparingTo("60.00");
        // 10 €/h × (25 % × 4 h + 50 % × 2 h) = 10 + 10
        assertThat(a.supplementAmount()).isEqualByComparingTo("20.00");
        assertThat(a.total()).isEqualByComparingTo("80.00");

        // Un festivo entre semana cuenta igual que un domingo
        Instant th = at("2026-12-08", "10:00");
        assertThat(Pricing.price(th, th.plusSeconds(3600), 60, r, null, Set.of(LocalDate.parse("2026-12-08")))
            .holidayMinutes()).isEqualTo(60);
    }

    @Test
    void supplementMinutesNeverExceedThePaidMinutes() {
        Rate r = rate("10", "0", "100", "0");
        Instant s = at("2026-12-01", "23:00");
        Pricing.Amounts a = Pricing.price(s, s.plusSeconds(60 * 7), 0, r, null, Set.of());
        assertThat(a.nightMinutes()).isZero();
        assertThat(a.total()).isEqualByComparingTo("0.00");
    }

    @Test
    void daylightSavingNightIsPricedOnItsRealDuration() {
        // Noche del 24 al 25-oct-2026 (cambio de hora): 22:00–06:00 son 9 h reales
        Rate r = rate("10", "0", "0", "0");
        Instant s = at("2026-10-24", "22:00");
        Instant e = at("2026-10-25", "06:00");
        assertThat(Pricing.clientMinutes(s, e)).isEqualTo(540);
        assertThat(Pricing.price(s, e, Pricing.clientMinutes(s, e), r, null, Set.of()).baseAmount())
            .isEqualByComparingTo("90.00");
    }

    @Test
    void theMostSpecificValidRateIsUsed() {
        LocalDate d = LocalDate.parse("2026-12-01");
        Rate general = rate("10", "0.2", "0", "0");
        Rate byType = new Rate(UUID.randomUUID(), Party.TRABAJADOR, null, TYPE, BigDecimal.valueOf(11),
            BigDecimal.ZERO, null, null, LocalDate.parse("2026-01-01"), null, 0);
        Rate byWorker = new Rate(UUID.randomUUID(), Party.TRABAJADOR, WORKER, null, BigDecimal.valueOf(12),
            BigDecimal.ZERO, null, null, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-11-30"), 0);
        List<Rate> all = List.of(general, byType, byWorker);
        assertThat(Pricing.resolve(all, WORKER, TYPE, d)).contains(byType); // la del trabajador ya no está vigente
        assertThat(Pricing.resolve(all, WORKER, TYPE, d.minusDays(1))).contains(byWorker);
        assertThat(Pricing.resolve(all, UUID.randomUUID(), UUID.randomUUID(), d)).contains(general);
        assertThat(Pricing.resolve(List.of(byWorker), UUID.randomUUID(), TYPE, d)).isEmpty();
    }

    @Test
    void rateValidation() {
        assertThatThrownBy(() -> rate("-1", "0", "0", "0")).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> rate("10", "11", "0", "0")).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> Rate.create(Party.CLIENTE, null, null, BigDecimal.TEN, BigDecimal.ZERO, null, null,
            LocalDate.parse("2026-02-01"), LocalDate.parse("2026-01-01"))).isInstanceOf(InvalidInputException.class);
    }

    @Test
    void settlementLifecycleAndApprovalNeedsNoIssues() {
        Instant now = Instant.parse("2026-12-31T10:00:00Z");
        Settlement s = Settlement.draft(Party.TRABAJADOR, WORKER, LocalDate.parse("2026-12-01"),
            LocalDate.parse("2026-12-31"), UUID.randomUUID(), now);
        Rate r = rate("12", "0.25", "0", "0");
        Instant start = at("2026-12-01", "09:00");
        Pricing.Amounts a = Pricing.price(start, start.plusSeconds(4 * 3600), 240, r, BigDecimal.TEN, Set.of());
        List<SettlementLine> ok = new ArrayList<>(List.of(SettlementLine.priced(s.id(), Party.TRABAJADOR,
            UUID.randomUUID(), UUID.randomUUID(), start, "Aseo", r, a, List.of())));
        Settlement totals = s.withTotals(ok, List.of(Adjustment.create(s.id(), new BigDecimal("-5"), "Anticipo",
            null, now)));
        assertThat(totals.linesTotal()).isEqualByComparingTo("50.50");
        assertThat(totals.total()).isEqualByComparingTo("45.50");

        List<SettlementLine> withIssue = List.of(SettlementLine.withoutRate(s.id(), Party.TRABAJADOR,
            UUID.randomUUID(), UUID.randomUUID(), start, "Aseo", 60, BigDecimal.ZERO, List.of("Sin tarifa")));
        assertThatThrownBy(() -> totals.approve(withIssue, null, now)).isInstanceOf(SettlementStateException.class)
            .hasMessageContaining("1 servicio con incidencias");
        Settlement approved = totals.approve(ok, null, now);
        assertThatThrownBy(approved::requireDraft).isInstanceOf(SettlementStateException.class);
        Settlement paid = approved.markPaid(now);
        assertThat(paid.status()).isEqualTo(SettlementStatus.PAGADA);
        assertThatThrownBy(() -> paid.cancel("x", now)).isInstanceOf(SettlementStateException.class);
        assertThat(approved.cancel("Error de periodo", now).status()).isEqualTo(SettlementStatus.ANULADA);
        assertThatThrownBy(() -> Settlement.draft(Party.CLIENTE, UUID.randomUUID(), LocalDate.parse("2026-01-01"),
            LocalDate.parse("2026-06-01"), null, now)).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> Adjustment.create(s.id(), BigDecimal.ZERO, "x", null, now))
            .isInstanceOf(InvalidInputException.class);
    }
}
