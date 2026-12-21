package com.somoscuidadores.pv.billing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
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
        return Rate.create(Party.TRABAJADOR, null, null, new BigDecimal(hourly), null, new BigDecimal(perKm),
            new BigDecimal(night), new BigDecimal(holiday), LocalDate.parse("2026-01-01"), null);
    }

    /** Tarifa de cobro al cliente de la especificación: 24,20 €/h L-V, 31,19 €/h sáb-dom, 0,50 €/km. */
    static Rate clientRate() {
        return Rate.create(Party.CLIENTE, null, null, new BigDecimal("24.20"), new BigDecimal("31.19"),
            new BigDecimal("0.50"), null, null, LocalDate.parse("2026-01-01"), null);
    }

    /** Precio de un servicio con horas reales de {@code from} a {@code to}. */
    static Pricing.Amounts service(Rate r, String day, String from, String to, String km, Set<LocalDate> holidays) {
        Instant s = at(day, from);
        Instant e = to.compareTo(from) >= 0 ? at(day, to) : at(LocalDate.parse(day).plusDays(1).toString(), to);
        return Pricing.price(s, e, Pricing.billableMinutes(s, e), r, km == null ? null : new BigDecimal(km), holidays);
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
                total = total.add(Pricing.price(s, e, Pricing.billableMinutes(s, e), r, km, Set.of()).total());
                services++;
            }
            day = day.plusDays(1);
        }
        assertThat(total).isEqualByComparingTo("1047.50");
    }

    @Test
    void realMinutesAreRoundedToTheNearestQuarterOfAnHour() {
        Instant s = at("2026-12-01", "09:00");
        assertThat(Pricing.billableMinutes(s, s.plusSeconds(60 * 127))).isEqualTo(120); // 2 h 7 min
        assertThat(Pricing.billableMinutes(s, s.plusSeconds(60 * 128))).isEqualTo(135); // 2 h 8 min
        assertThat(Pricing.billableMinutes(s, s.plusSeconds(60 * 5))).isZero();
        assertThat(Pricing.billableMinutes(s, s.plusSeconds(60 * 113))).isEqualTo(120); // 1 h 53 min → 2 h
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
        assertThat(Pricing.billableMinutes(s, e)).isEqualTo(540);
        assertThat(Pricing.price(s, e, Pricing.billableMinutes(s, e), r, null, Set.of()).baseAmount())
            .isEqualByComparingTo("90.00");
    }

    @Test
    void groupRatesSitBetweenTheTypeAndTheGeneralRateAndAPersonalRateWins() {
        LocalDate d = LocalDate.parse("2026-12-01");
        UUID client = UUID.randomUUID();
        UUID houseType = UUID.randomUUID();
        Rate general = rate("24.20", "0.5", "0", "0");
        Rate houses = Rate.create(Party.TRABAJADOR, null, null, ServiceCategory.CASA, new BigDecimal("20"), null,
            new BigDecimal("0.4"), null, null, LocalDate.parse("2026-01-01"), null);
        Rate transfers = Rate.create(Party.TRABAJADOR, null, null, ServiceCategory.TRASLADO, new BigDecimal("22"),
            null, new BigDecimal("0.6"), null, null, LocalDate.parse("2026-01-01"), null);
        Rate particular = Rate.create(Party.TRABAJADOR, client, null, null, new BigDecimal("30"), null,
            BigDecimal.ZERO, null, null, LocalDate.parse("2026-01-01"), null);
        List<Rate> all = List.of(general, houses, transfers, particular);
        assertThat(Pricing.resolve(all, UUID.randomUUID(), houseType, ServiceCategory.CASA, d)).contains(houses);
        assertThat(Pricing.resolve(all, UUID.randomUUID(), houseType, ServiceCategory.TRASLADO, d)).contains(transfers);
        assertThat(Pricing.resolve(all, UUID.randomUUID(), houseType, ServiceCategory.OTRO, d)).contains(general);
        assertThat(Pricing.resolve(all, client, houseType, ServiceCategory.CASA, d)).contains(particular);
        assertThatThrownBy(() -> Rate.create(Party.CLIENTE, null, houseType, ServiceCategory.CASA, BigDecimal.TEN,
            null, BigDecimal.ZERO, null, null, d, null)).hasMessageContaining("no los dos");
    }

    @Test
    void theMostSpecificValidRateIsUsed() {
        LocalDate d = LocalDate.parse("2026-12-01");
        Rate general = rate("10", "0.2", "0", "0");
        Rate byType = new Rate(UUID.randomUUID(), Party.TRABAJADOR, null, TYPE, null, BigDecimal.valueOf(11), null,
            BigDecimal.ZERO, null, null, LocalDate.parse("2026-01-01"), null, 0);
        Rate byWorker = new Rate(UUID.randomUUID(), Party.TRABAJADOR, WORKER, null, null, BigDecimal.valueOf(12), null,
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
        assertThatThrownBy(() -> Rate.create(Party.CLIENTE, null, null, BigDecimal.TEN, new BigDecimal("1001"),
            BigDecimal.ZERO, null, null, LocalDate.parse("2026-01-01"), null)).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> Rate.create(Party.CLIENTE, null, null, BigDecimal.TEN, null, BigDecimal.ZERO, null, null,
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
        assertThatThrownBy(() -> approved.markPaid(now)).isInstanceOf(SettlementStateException.class)
            .hasMessageContaining("45.50 € pendientes");
        Settlement partial = approved.registerPayment(new BigDecimal("20"), now);
        assertThat(partial.status()).isEqualTo(SettlementStatus.APROBADA);
        assertThat(partial.outstanding()).isEqualByComparingTo("25.50");
        assertThatThrownBy(() -> partial.registerPayment(new BigDecimal("25.51"), now))
            .isInstanceOf(InvalidInputException.class).hasMessageContaining("supera lo pendiente (25.50 €)");
        assertThatThrownBy(() -> partial.registerPayment(BigDecimal.ZERO, now)).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> partial.cancel("x", now)).isInstanceOf(SettlementStateException.class)
            .hasMessageContaining("pagos registrados");
        Settlement paid = partial.registerPayment(new BigDecimal("25.50"), now);
        assertThat(paid.status()).isEqualTo(SettlementStatus.PAGADA);
        assertThat(paid.paidTotal()).isEqualByComparingTo("45.50");
        assertThat(paid.paidAt()).isEqualTo(now);
        assertThatThrownBy(() -> paid.cancel("x", now)).isInstanceOf(SettlementStateException.class);
        assertThat(approved.cancel("Error de periodo", now).status()).isEqualTo(SettlementStatus.ANULADA);
        assertThatThrownBy(() -> Settlement.draft(Party.CLIENTE, UUID.randomUUID(), LocalDate.parse("2026-01-01"),
            LocalDate.parse("2026-06-01"), null, now)).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> Adjustment.create(s.id(), BigDecimal.ZERO, "x", null, now))
            .isInstanceOf(InvalidInputException.class);
    }

    // ================================================================== cobro al cliente por horas y km

    @Test
    void specExampleTuesdayDoctorVisit2HoursAnd10KmIs53Euros40() {
        // Martes 1-dic-2026, acompañamiento al médico de 10:00 a 12:00 y 10 km
        Pricing.Amounts a = service(clientRate(), "2026-12-01", "10:00", "12:00", "10", Set.of());
        assertThat(a.minutes()).isEqualTo(120);
        assertThat(a.weekendMinutes()).isZero();
        assertThat(a.timeAmount()).isEqualByComparingTo("48.40");   // 2 × 24,20
        assertThat(a.kmAmount()).isEqualByComparingTo("5.00");      // 10 × 0,50
        assertThat(a.total()).isEqualByComparingTo("53.40");
    }

    @Test
    void everyWeekdayUsesTheWeekdayRate() {
        // Del lunes 30-nov al viernes 4-dic de 2026: 1 h cada día
        for (String day : List.of("2026-11-30", "2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04")) {
            Pricing.Amounts a = service(clientRate(), day, "09:00", "10:00", null, Set.of());
            assertThat(a.weekendMinutes()).as(day).isZero();
            assertThat(a.total()).as(day).isEqualByComparingTo("24.20");
        }
    }

    @Test
    void saturdaysAndSundaysUseTheWeekendRate() {
        Pricing.Amounts saturday = service(clientRate(), "2026-12-05", "10:00", "12:00", "10", Set.of());
        assertThat(saturday.weekendMinutes()).isEqualTo(120);
        assertThat(saturday.timeAmount()).isEqualByComparingTo("62.38");   // 2 × 31,19
        assertThat(saturday.total()).isEqualByComparingTo("67.38");        // + 10 km × 0,50
        Pricing.Amounts sunday = service(clientRate(), "2026-12-06", "09:00", "12:30", null, Set.of());
        assertThat(sunday.timeAmount()).isEqualByComparingTo("109.17");    // 3,5 × 31,19 = 109,165
    }

    @Test
    void aWeekdayHolidayUsesTheWeekendRate() {
        // Martes 8-dic-2026 (Inmaculada Concepción) dado de alta como festivo
        Pricing.Amounts a = service(clientRate(), "2026-12-08", "10:00", "12:00", null,
            Set.of(LocalDate.parse("2026-12-08")));
        assertThat(a.weekendMinutes()).isEqualTo(120);
        assertThat(a.total()).isEqualByComparingTo("62.38");
        assertThat(a.holidayMinutes()).as("sin % de festivo encima del precio de fin de semana").isZero();
    }

    @Test
    void aServiceCrossingFridayMidnightPricesEachPartAtItsRate() {
        // Viernes 4-dic 23:00 → sábado 5-dic 01:00: 1 h a 24,20 y 1 h a 31,19
        Pricing.Amounts a = service(clientRate(), "2026-12-04", "23:00", "01:00", null, Set.of());
        assertThat(a.minutes()).isEqualTo(120);
        assertThat(a.weekendMinutes()).isEqualTo(60);
        assertThat(a.total()).isEqualByComparingTo("55.39");
        // Domingo 6-dic 23:00 → lunes 01:00: 1 h de fin de semana y 1 h laborable
        assertThat(service(clientRate(), "2026-12-06", "23:00", "01:00", null, Set.of()).total())
            .isEqualByComparingTo("55.39");
    }

    @Test
    void theRealDurationIsChargedRoundedToTheQuarterHour() {
        // 1 h 52 min → 1 h 45 min; 1 h 53 min → 2 h; 37 min → 30 min; 38 min → 45 min
        assertThat(service(clientRate(), "2026-12-01", "10:00", "11:52", null, Set.of()).total())
            .isEqualByComparingTo("42.35");   // 1,75 × 24,20
        assertThat(service(clientRate(), "2026-12-01", "10:00", "11:53", null, Set.of()).total())
            .isEqualByComparingTo("48.40");
        assertThat(service(clientRate(), "2026-12-01", "10:00", "10:37", null, Set.of()).minutes()).isEqualTo(30);
        assertThat(service(clientRate(), "2026-12-01", "10:00", "10:38", null, Set.of()).minutes()).isEqualTo(45);
        // En fin de semana con redondeo hacia abajo, los minutos de fin de semana no superan los cobrados
        Pricing.Amounts sat = service(clientRate(), "2026-12-05", "10:00", "11:52", null, Set.of());
        assertThat(sat.weekendMinutes()).isEqualTo(105);
        assertThat(sat.total()).isEqualByComparingTo("54.58");   // 1,75 × 31,19 = 54,5825
        // Redondeado hacia arriba, entero en fin de semana: los 2 h se cobran al precio de fin de semana
        Pricing.Amounts up = service(clientRate(), "2026-12-05", "10:00", "11:53", null, Set.of());
        assertThat(up.weekendMinutes()).isEqualTo(120);
        assertThat(up.total()).isEqualByComparingTo("62.38");
    }

    @Test
    void kilometresAreChargedAt50CentsWithCentRounding() {
        assertThat(service(clientRate(), "2026-12-01", "10:00", "10:00", "0", Set.of()).total())
            .isEqualByComparingTo("0.00");
        Pricing.Amounts a = service(clientRate(), "2026-12-01", "10:00", "11:00", "12.35", Set.of());
        assertThat(a.km()).isEqualByComparingTo("12.35");
        assertThat(a.kmAmount()).isEqualByComparingTo("6.18");  // 6,175 → 6,18
        assertThat(a.total()).isEqualByComparingTo("30.38");     // 24,20 + 6,18
        assertThat(service(clientRate(), "2026-12-05", "10:00", "11:00", "37", Set.of()).total())
            .isEqualByComparingTo("49.69");                     // 31,19 + 18,50
    }

    @Test
    void clientAndWorkerAreCalculatedSeparatelyWithTheirOwnRates() {
        Rate worker = Rate.create(Party.TRABAJADOR, null, null, new BigDecimal("12"), new BigDecimal("14"),
            new BigDecimal("0.25"), null, null, LocalDate.parse("2026-01-01"), null);
        Pricing.Amounts client = service(clientRate(), "2026-12-05", "10:00", "12:00", "10", Set.of());
        Pricing.Amounts pay = service(worker, "2026-12-05", "10:00", "12:00", "10", Set.of());
        assertThat(client.total()).isEqualByComparingTo("67.38");
        assertThat(pay.total()).isEqualByComparingTo("30.50");  // 2 × 14 + 10 × 0,25
        assertThat(client.total().subtract(pay.total())).isEqualByComparingTo("36.88");
    }
}
