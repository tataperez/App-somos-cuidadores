package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import com.somoscuidadores.pv.support.MovableClock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Facturación de servicios por tiempo trabajado y km: tarifa general de cliente de la migración (24,20 €/h de lunes a
 * viernes, 31,19 €/h sábados, domingos y festivos, 0,50 €/km), detalle del cálculo, cobro sin duplicados, pagos
 * parciales, cuentas por cobrar e informe de ingresos, km y rentabilidad.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + FinanceIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(FinanceIT.TestBeans.class)
class FinanceIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final LocalDate TUESDAY = LocalDate.parse("2027-03-02");
    static final LocalDate SATURDAY = LocalDate.parse("2027-03-06");
    static final LocalDate HOLIDAY = LocalDate.parse("2027-03-19"); // viernes
    static boolean workerRateCreated;

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock(BusinessTime.ZONE);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MovableClock clock;

    ApiClient api;
    String admin;
    String typeId;

    @BeforeEach
    void setUp() {
        clock.set(null);
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        if (!workerRateCreated) {
            // Lo que se paga al trabajador es otra tarifa, independiente: 12 €/h L-V, 14 €/h fin de semana, 0,25 €/km
            Res r = api.post("/api/v1/rates", Map.of("party", "TRABAJADOR", "hourlyAmount", 12,
                "weekendHourlyAmount", 14, "perKmAmount", 0.25, "validFrom", "2026-01-01"), admin);
            assertThat(r.status()).as(r.body()).isEqualTo(201);
            workerRateCreated = true;
        }
    }

    @Test
    void theGeneralClientRateOfTheSpecIsLoaded() {
        JsonNode general = null;
        for (JsonNode r : api.get("/api/v1/rates?party=CLIENTE", admin).node()) {
            if (!r.has("partyId") && !r.has("serviceTypeId")) {
                general = r;
            }
        }
        assertThat(general).isNotNull();
        assertThat(general.get("hourlyAmount").decimalValue()).isEqualByComparingTo("24.20");
        assertThat(general.get("weekendHourlyAmount").decimalValue()).isEqualByComparingTo("31.19");
        assertThat(general.get("perKmAmount").decimalValue()).isEqualByComparingTo("0.50");
    }

    @Test
    void kilometersPerDayShowWhatTheWorkerDroveAndWhatIsPaidAndBilled() {
        // Otro mes, para no alterar las cifras de marzo que comprueban las demás pruebas
        LocalDate day = LocalDate.parse("2027-04-06");
        Home home = home("Familia Km Diarios");
        String w = worker("Km Diarios");
        String morning = assigned(home, day, "10:00", "12:00", w);
        String afternoon = assigned(home, day, "15:00", "16:00", w);
        clock.set(at(day.plusDays(1), "20:00"));
        hours(morning, day, "10:00", "12:00", 10);
        hours(afternoon, day, "15:00", "16:00", 4);
        authorizeServiceKm(morning, 10); // revisados; los 4 de la tarde siguen por revisar

        JsonNode days = api.get("/api/v1/billing/km-daily?from=" + day + "&to=" + day + "&workerId=" + w,
            admin).node();
        assertThat(days).hasSize(1);
        JsonNode d = days.get(0);
        assertThat(d.get("day").asString()).isEqualTo(day.toString());
        assertThat(d.get("services").asInt()).isEqualTo(2);
        assertThat(d.get("recordedKm").decimalValue()).isEqualByComparingTo("14");
        // Solo cuentan los revisados: 10 km × 0,25 € a la trabajadora y 10 km × 0,50 € al cliente
        assertThat(d.get("payableKm").decimalValue()).isEqualByComparingTo("10");
        assertThat(d.get("workerAmount").decimalValue()).isEqualByComparingTo("2.50");
        assertThat(d.get("billableKm").decimalValue()).isEqualByComparingTo("10");
        assertThat(d.get("clientAmount").decimalValue()).isEqualByComparingTo("5.00");
        // Lo declarado por revisar, con lo que supondría si se aprueba tal cual
        assertThat(d.get("pendingRecords").asInt()).isEqualTo(1);
        assertThat(d.get("pendingWorkerAmount").decimalValue()).isEqualByComparingTo("1.00");
        assertThat(d.get("pendingClientAmount").decimalValue()).isEqualByComparingTo("2.00");
        assertThat(d.get("missingRate").asBoolean()).isFalse();

        assertThat(api.get("/api/v1/billing/km-daily?from=" + SATURDAY + "&to=" + TUESDAY, admin).status())
            .isEqualTo(400);
    }

    @Test
    void weekdayAndWeekendServicesAreBilledPaidCollectedAndReported() {
        Home home = home("Familia Médico");
        String w = worker("Acompañante");

        // Martes: acompañamiento al médico de 10:00 a 12:00 y 10 km (ejemplo de la especificación)
        String tue = assigned(home, TUESDAY, "10:00", "12:00", w);
        String sat = assigned(home, SATURDAY, "10:00", "12:00", w);
        clock.set(at(SATURDAY, "20:00"));
        hours(tue, TUESDAY, "10:00", "12:00", 10);
        hours(sat, SATURDAY, "10:00", "12:00", 10);
        authorizeServiceKm(tue, 10);
        authorizeServiceKm(sat, 10);

        // Detalle del cálculo de cada servicio (provisional: aún sin liquidar)
        JsonNode t = api.get("/api/v1/billing/services/" + tue, admin).node();
        assertThat(t.get("completed").asBoolean()).isTrue();
        JsonNode c = t.get("client");
        assertThat(c.get("settled").asBoolean()).isFalse();
        JsonNode cl = c.get("line");
        assertThat(cl.get("minutes").asInt()).isEqualTo(120);
        assertThat(cl.get("weekendMinutes").asInt()).isZero();
        assertThat(cl.get("hourlyAmount").decimalValue()).isEqualByComparingTo("24.20");
        assertThat(cl.get("perKmAmount").decimalValue()).isEqualByComparingTo("0.50");
        assertThat(cl.get("km").decimalValue()).isEqualByComparingTo("10");
        assertThat(cl.get("timeAmount").decimalValue()).isEqualByComparingTo("48.40");
        assertThat(cl.get("kmAmount").decimalValue()).isEqualByComparingTo("5.00");
        assertThat(cl.get("total").decimalValue()).isEqualByComparingTo("53.40");
        // El trabajador, por separado y con su tarifa: 2 × 12 + 10 × 0,25
        assertThat(t.get("worker").get("line").get("total").decimalValue()).isEqualByComparingTo("26.50");
        assertThat(t.get("margin").decimalValue()).isEqualByComparingTo("26.90");

        JsonNode s = api.get("/api/v1/billing/services/" + sat, admin).node();
        assertThat(s.get("client").get("line").get("weekendMinutes").asInt()).isEqualTo(120);
        assertThat(s.get("client").get("line").get("timeAmount").decimalValue()).isEqualByComparingTo("62.38");
        assertThat(s.get("client").get("line").get("total").decimalValue()).isEqualByComparingTo("67.38");
        assertThat(s.get("worker").get("line").get("total").decimalValue()).isEqualByComparingTo("30.50");

        // Un servicio sin realizar no tiene cálculo
        String pending = assigned(home, SATURDAY.plusDays(14), "10:00", "11:00", w);
        assertThat(api.get("/api/v1/billing/services/" + pending, admin).node().get("completed").asBoolean()).isFalse();

        // Cobro al cliente: 53,40 + 67,38; las cifras quedan guardadas con la tarifa aplicada
        JsonNode draft = api.post("/api/v1/settlements", Map.of("party", "CLIENTE", "partyId", home.clientId,
            "from", TUESDAY.toString(), "to", SATURDAY.toString()), admin).node();
        assertThat(draft.get("total").decimalValue()).isEqualByComparingTo("120.78");
        String id = draft.get("id").asString();
        JsonNode approved = api.post("/api/v1/settlements/" + id + "/approve", Map.of("version",
            draft.get("version").asLong()), admin).node();
        assertThat(approved.get("outstanding").decimalValue()).isEqualByComparingTo("120.78");
        JsonNode settled = api.get("/api/v1/billing/services/" + tue, admin).node().get("client");
        assertThat(settled.get("settled").asBoolean()).isTrue();
        assertThat(settled.get("settlementId").asString()).isEqualTo(id);
        assertThat(settled.get("settlementStatus").asString()).isEqualTo("APROBADA");

        // Sin cobros duplicados: los mismos servicios no entran en otro cobro
        Res again = api.post("/api/v1/settlements", Map.of("party", "CLIENTE", "partyId", home.clientId,
            "from", TUESDAY.toString(), "to", SATURDAY.toString()), admin);
        assertThat(again.status()).isEqualTo(422);

        // Cuentas por cobrar y pagos recibidos (parciales)
        assertThat(receivable(id)).isNotNull();
        Res first = api.post("/api/v1/settlements/" + id + "/payments", Map.of("version", approved.get("version")
            .asLong(), "amount", 50, "method", "TRANSFERENCIA", "reference", "Transferencia marzo"), admin);
        assertThat(first.status()).as(first.body()).isEqualTo(200);
        JsonNode afterFirst = first.node();
        assertThat(afterFirst.get("status").asString()).isEqualTo("APROBADA");
        assertThat(afterFirst.get("outstanding").decimalValue()).isEqualByComparingTo("70.78");
        assertThat(receivable(id).get("outstanding").decimalValue()).isEqualByComparingTo("70.78");

        Res tooMuch = api.post("/api/v1/settlements/" + id + "/payments", Map.of("version", afterFirst.get("version")
            .asLong(), "amount", 80, "method", "BIZUM"), admin);
        assertThat(tooMuch.status()).isEqualTo(400);
        assertThat(tooMuch.body()).contains("supera lo pendiente (70.78 €)");
        Res future = api.post("/api/v1/settlements/" + id + "/payments", Map.of("version", afterFirst.get("version")
            .asLong(), "amount", 10, "method", "BIZUM", "paidOn", SATURDAY.plusDays(1).toString()), admin);
        assertThat(future.status()).isEqualTo(400);
        Res noMethod = api.post("/api/v1/settlements/" + id + "/payments", Map.of("version", afterFirst.get("version")
            .asLong(), "amount", 10), admin);
        assertThat(noMethod.status()).isEqualTo(400);

        // Sin importe: se cobra todo lo pendiente → PAGADA y sale de cuentas por cobrar
        JsonNode paid = api.post("/api/v1/settlements/" + id + "/payments", Map.of("version", afterFirst.get("version")
            .asLong(), "method", "DOMICILIACION"), admin).node();
        assertThat(paid.get("status").asString()).isEqualTo("PAGADA");
        assertThat(paid.get("paidTotal").decimalValue()).isEqualByComparingTo("120.78");
        assertThat(paid.get("payments").size()).isEqualTo(2);
        assertThat(java.util.stream.StreamSupport.stream(paid.get("payments").spliterator(), false)
            .map(p -> p.get("amount").decimalValue().stripTrailingZeros().toPlainString()).toList())
            .containsExactlyInAnyOrder("50", "70.78");
        assertThat(receivable(id)).isNull();
        // Los pagos son un registro contable: la base de datos impide cambiarlos
        assertThatThrownBy(() -> jdbc.update("update settlement_payment set amount = 1 where settlement_id = ?::uuid", id))
            .hasMessageContaining("no se pueden modificar");

        // Informe del mes: ingresos, coste, km y rentabilidad por trabajador y por servicio
        JsonNode report = api.get("/api/v1/reports/finance?from=2027-03-01&to=2027-03-10", admin).node();
        JsonNode totals = report.get("totals");
        assertThat(totals.get("services").asInt()).isEqualTo(2);
        assertThat(totals.get("clientMinutes").asInt()).isEqualTo(240);
        assertThat(totals.get("income").decimalValue()).isEqualByComparingTo("120.78");
        assertThat(totals.get("timeIncome").decimalValue()).isEqualByComparingTo("110.78");
        assertThat(totals.get("kmIncome").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(totals.get("cost").decimalValue()).isEqualByComparingTo("57.00");
        assertThat(totals.get("margin").decimalValue()).isEqualByComparingTo("63.78");
        assertThat(totals.get("clientKm").decimalValue()).isEqualByComparingTo("20");
        assertThat(totals.get("workerKm").decimalValue()).isEqualByComparingTo("20");
        assertThat(totals.get("collected").decimalValue()).isEqualByComparingTo("120.78");
        assertThat(totals.get("provisional").asInt()).as("el pago al trabajador aún no está liquidado").isEqualTo(2);
        JsonNode month = report.get("months").get(0);
        assertThat(month.get("month").asString()).isEqualTo("2027-03");
        assertThat(month.get("income").decimalValue()).isEqualByComparingTo("120.78");
        assertThat(month.get("collected").decimalValue()).isEqualByComparingTo("120.78");
        JsonNode byWorker = report.get("workers").get(0);
        assertThat(byWorker.get("workerId").asString()).isEqualTo(w);
        assertThat(byWorker.get("services").asInt()).isEqualTo(2);
        assertThat(byWorker.get("margin").decimalValue()).isEqualByComparingTo("63.78");
        assertThat(report.get("services").size()).isEqualTo(2);
        assertThat(report.get("services").get(0).get("income").decimalValue()).isEqualByComparingTo("53.40");
        assertThat(report.get("services").get(0).get("margin").decimalValue()).isEqualByComparingTo("26.90");
        assertThat(api.get("/api/v1/reports/finance?from=2027-01-01&to=2028-03-01", admin).status()).isEqualTo(400);
    }

    @Test
    void aWeekdayHolidayIsBilledAtTheWeekendRate() {
        assertThat(api.post("/api/v1/holidays", Map.of("day", HOLIDAY.toString(), "name", "San José"), admin)
            .status()).isIn(201, 409);
        Home home = home("Familia Festivo");
        String w = worker("Festivo");
        String s = assigned(home, HOLIDAY, "10:00", "12:00", w);
        clock.set(at(HOLIDAY, "13:00"));
        hours(s, HOLIDAY, "10:00", "11:53", null); // 1 h 53 min reales → 2 h
        JsonNode line = api.get("/api/v1/billing/services/" + s, admin).node().get("client").get("line");
        assertThat(line.get("minutes").asInt()).isEqualTo(120);
        assertThat(line.get("weekendMinutes").asInt()).isEqualTo(120);
        assertThat(line.get("total").decimalValue()).isEqualByComparingTo("62.38");
    }

    @Test
    void onlyAdministrationSeesTheMoney() {
        String email = "c-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        api.post("/api/v1/users", Map.of("email", email, "fullName", "Coordinación", "role", "COORDINADOR",
            "password", "contraseña de prueba 1"), admin);
        String coordinator = api.login(email, "contraseña de prueba 1");
        assertThat(api.get("/api/v1/billing/services/" + UUID.randomUUID(), coordinator).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/reports/finance?from=2027-03-01&to=2027-03-31", coordinator).status())
            .isEqualTo(403);
        assertThat(api.get("/api/v1/settlements/receivables", coordinator).status()).isEqualTo(403);
        // Solo la administración liquida: ni la coordinación ni un trabajador ven ni cambian importes
        String path = "/api/v1/services/" + UUID.randomUUID() + "/worker-settlement";
        assertThat(api.get(path, coordinator).status()).isEqualTo(403);
        assertThat(api.put(path + "/final-amount", Map.of("amount", 1, "reason", "x"), coordinator).status())
            .isEqualTo(403);
    }

    // ------------------------------------------------------------------ liquidación del trabajador por servicio

    /** Tarifa propia: 10 €/h L-V, 15 €/h fin de semana y festivos, 0,30 €/km y 20 % nocturno (22-06 h). */
    private String workerWithOwnRate(String name) {
        String w = worker(name);
        Res r = api.post("/api/v1/rates", Map.of("party", "TRABAJADOR", "partyId", w, "hourlyAmount", 10,
            "weekendHourlyAmount", 15, "perKmAmount", 0.30, "nightPct", 20, "validFrom", "2027-01-01"), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return w;
    }

    private String done(Home home, String w, LocalDate day, String from, String to, Integer km, boolean authorize) {
        clock.set(null); // se crea con la hora real (en el futuro) y se registra como hecho dos días después
        String s = assigned(home, day, from, to, w);
        clock.set(at(day.plusDays(2), "09:00"));
        hours(s, day, from, to, km);
        if (authorize && km != null) {
            authorizeServiceKm(s, km);
        }
        return s;
    }

    private JsonNode ws(String serviceId) {
        Res r = api.get("/api/v1/services/" + serviceId + "/worker-settlement", admin);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.node();
    }

    private JsonNode wsPost(String serviceId, String action, Map<String, Object> body, int expected) {
        Res r = api.post("/api/v1/services/" + serviceId + "/worker-settlement/" + action, body, admin);
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r.node();
    }

    @Test
    void workerSettlementOfAWeekdayServiceIsCalculatedModifiedConfirmedAndPaidKeepingTheOriginal() {
        Home home = home("Familia Liquida");
        String w = workerWithOwnRate("Liquida Laborable");
        String s = done(home, w, LocalDate.parse("2027-04-13"), "10:00", "12:00", 10, true); // martes

        // Sin liquidar: el cálculo automático ya se ve, pero está pendiente
        JsonNode pending = ws(s);
        assertThat(pending.get("state").asString()).isEqualTo("PENDIENTE");
        assertThat(pending.get("calculatedAmount").decimalValue()).isEqualByComparingTo("23.00");

        // Calcular: 2 h × 10 € + 10 km × 0,30 € = 23,00 €, con la tarifa copiada
        JsonNode calc = wsPost(s, "calculate", Map.of(), 200);
        assertThat(calc.get("state").asString()).isEqualTo("CALCULADA");
        assertThat(calc.get("perService").asBoolean()).isTrue();
        JsonNode line = calc.get("line");
        assertThat(line.get("minutes").asInt()).isEqualTo(120);
        assertThat(line.get("hourlyAmount").decimalValue()).isEqualByComparingTo("10");
        assertThat(line.get("perKmAmount").decimalValue()).isEqualByComparingTo("0.30");
        assertThat(line.get("km").decimalValue()).isEqualByComparingTo("10");
        assertThat(line.get("timeAmount").decimalValue()).isEqualByComparingTo("20.00");
        assertThat(line.get("kmAmount").decimalValue()).isEqualByComparingTo("3.00");
        assertThat(calc.get("finalAmount").decimalValue()).isEqualByComparingTo("23.00");
        // Nunca dos liquidaciones del mismo servicio
        assertThat(wsPost(s, "calculate", Map.of(), 422).toString()).contains("ya tiene una liquidación");

        // La administración decide pagar 30 €: se conserva el cálculo, la diferencia, el motivo y quién lo hizo
        Res fix = api.put("/api/v1/services/" + s + "/worker-settlement/final-amount", Map.of("amount", 30,
            "reason", "Se quedó más tiempo esperando al médico"), admin);
        assertThat(fix.status()).as(fix.body()).isEqualTo(200);
        JsonNode m = fix.node();
        assertThat(m.get("calculatedAmount").decimalValue()).isEqualByComparingTo("23.00");
        assertThat(m.get("finalAmount").decimalValue()).isEqualByComparingTo("30.00");
        assertThat(m.get("difference").decimalValue()).isEqualByComparingTo("7.00");
        assertThat(m.get("manual").asBoolean()).isTrue();
        JsonNode change = m.get("changes").get(0);
        assertThat(change.get("amount").decimalValue()).isEqualByComparingTo("7.00");
        assertThat(change.get("reason").asString()).isEqualTo("Se quedó más tiempo esperando al médico");
        assertThat(change.get("by").asString()).contains("jefa@pv.test");
        assertThat(change.get("at").asString()).isNotBlank();
        assertThat(api.put("/api/v1/services/" + s + "/worker-settlement/final-amount", Map.of("amount", 31),
            admin).status()).isEqualTo(400); // sin motivo no
        assertThat(jdbc.queryForObject("select count(*) from audit_log where action = 'LIQUIDACION_IMPORTE_FINAL' "
            + "and entity_id = ?", Integer.class, m.get("settlementId").asString())).isEqualTo(1);

        // Recalcular no pierde el importe fijado a mano
        assertThat(wsPost(s, "recalculate", Map.of(), 200).get("finalAmount").decimalValue())
            .isEqualByComparingTo("30.00");

        // Confirmar no es pagar
        long v = ws(s).get("version").asLong();
        JsonNode confirmed = wsPost(s, "confirm", Map.of("version", v), 200);
        assertThat(confirmed.get("state").asString()).isEqualTo("CONFIRMADA");
        assertThat(confirmed.get("outstanding").decimalValue()).isEqualByComparingTo("30.00");
        // Confirmada: el importe ya no se toca (sin cambios retroactivos)
        assertThat(api.put("/api/v1/services/" + s + "/worker-settlement/final-amount", Map.of("amount", 40,
            "reason", "Otro"), admin).status()).isEqualTo(422);
        assertThat(api.get("/api/v1/settlements/worker-totals?from=2027-04-01&to=2027-04-30", admin).node()
            .toString()).contains("Liquida Laborable");

        JsonNode paid = wsPost(s, "pay", Map.of("version", confirmed.get("version").asLong(), "paidOn",
            "2027-04-15", "method", "TRANSFERENCIA", "reference", "Nómina abril"), 200);
        assertThat(paid.get("state").asString()).isEqualTo("PAGADA");
        assertThat(paid.get("payments").get(0).get("reference").asString()).isEqualTo("Nómina abril");
        assertThat(paid.get("payments").get(0).get("paidOn").asString()).isEqualTo("2027-04-15");
        assertThat(paid.get("calculatedAmount").decimalValue()).isEqualByComparingTo("23.00");

        // Un periodo posterior del mismo trabajador no vuelve a incluir este servicio
        assertThat(api.post("/api/v1/settlements", Map.of("party", "TRABAJADOR", "partyId", w,
            "from", "2027-04-13", "to", "2027-04-13"), admin).status()).isEqualTo(422);
    }

    @Test
    void weekendHolidayAndOvernightServicesArePaidAtTheirRatesAndSupplements() {
        Home home = home("Familia Franjas");
        String w = workerWithOwnRate("Liquida Franjas");
        LocalDate holiday = LocalDate.parse("2027-04-22"); // jueves festivo
        Res h = api.post("/api/v1/holidays", Map.of("day", holiday.toString(), "name", "Festivo de prueba"), admin);
        assertThat(h.status()).as(h.body()).isIn(201, 409);

        // Sábado 10-12: 2 h × 15 €
        String sat = done(home, w, LocalDate.parse("2027-04-17"), "10:00", "12:00", null, false);
        JsonNode a = wsPost(sat, "calculate", Map.of(), 200).get("line");
        assertThat(a.get("weekendMinutes").asInt()).isEqualTo(120);
        assertThat(a.get("total").decimalValue()).isEqualByComparingTo("30.00");

        // Festivo entre semana 10-12: precio de festivo
        String hol = done(home, w, holiday, "10:00", "12:00", null, false);
        JsonNode b = wsPost(hol, "calculate", Map.of(), 200).get("line");
        assertThat(b.get("weekendMinutes").asInt()).isEqualTo(120);
        assertThat(b.get("total").decimalValue()).isEqualByComparingTo("30.00");

        // Viernes 22:00 → sábado 02:00 con 5 km: 2 h laborables nocturnas + 2 h de sábado nocturnas
        // 2 × 10 + 2 × 15 = 50 €; nocturno 20 % de 50 = 10 €; 5 km × 0,30 = 1,50 €  → 61,50 €
        String night = done(home, w, LocalDate.parse("2027-04-23"), "22:00", "02:00", 5, true);
        JsonNode c = wsPost(night, "calculate", Map.of(), 200).get("line");
        assertThat(c.get("minutes").asInt()).isEqualTo(240);
        assertThat(c.get("weekendMinutes").asInt()).isEqualTo(120);
        assertThat(c.get("nightMinutes").asInt()).isEqualTo(240);
        assertThat(c.get("baseAmount").decimalValue()).isEqualByComparingTo("50.00");
        assertThat(c.get("supplementAmount").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(c.get("kmAmount").decimalValue()).isEqualByComparingTo("1.50");
        assertThat(c.get("total").decimalValue()).isEqualByComparingTo("61.50");

        // Martes 20:00-23:00: solo la última hora es nocturna → 30 € + 20 % de 10 € = 32 €
        String evening = done(home, w, LocalDate.parse("2027-04-27"), "20:00", "23:00", null, false);
        JsonNode d = wsPost(evening, "calculate", Map.of(), 200).get("line");
        assertThat(d.get("nightMinutes").asInt()).isEqualTo(60);
        assertThat(d.get("total").decimalValue()).isEqualByComparingTo("32.00");
    }

    @Test
    void manualAmountWithoutCalculationCanBeConfirmedEvenWithKmPendingReview() {
        Home home = home("Familia Manual");
        String w = workerWithOwnRate("Liquida Manual");
        // 7 km declarados sin revisar: el cálculo automático tiene una incidencia
        String s = done(home, w, LocalDate.parse("2027-04-14"), "09:00", "10:00", 7, false);
        JsonNode calc = wsPost(s, "calculate", Map.of(), 200);
        assertThat(calc.get("line").get("issues").toString()).contains("km por revisar");
        assertThat(wsPost(s, "confirm", Map.of("version", calc.get("version").asLong()), 422).toString())
            .contains("incidencias");
        wsPost(s, "cancel", Map.of("version", calc.get("version").asLong(), "reason", "Se pagará a mano"), 200);
        assertThat(ws(s).get("state").asString()).isEqualTo("PENDIENTE");

        // Importe manual directamente sobre un servicio sin liquidación
        Res r = api.put("/api/v1/services/" + s + "/worker-settlement/final-amount", Map.of("amount", 18.5,
            "reason", "Acordado con la trabajadora"), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        JsonNode m = r.node();
        assertThat(m.get("state").asString()).isEqualTo("CALCULADA");
        assertThat(m.get("finalAmount").decimalValue()).isEqualByComparingTo("18.50");
        assertThat(m.get("calculatedAmount").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(wsPost(s, "confirm", Map.of("version", m.get("version").asLong()), 200).get("state").asString())
            .isEqualTo("CONFIRMADA");
        assertThat(api.put("/api/v1/services/" + s + "/worker-settlement/final-amount", Map.of("amount", -1,
            "reason", "x"), admin).status()).isEqualTo(400);
    }

    // ------------------------------------------------------------------ auxiliares

    record Home(String clientId, String recipientId) {
    }

    private JsonNode receivable(String settlementId) {
        for (JsonNode r : api.get("/api/v1/settlements/receivables", admin).node()) {
            if (settlementId.equals(r.get("settlementId").asString())) {
                return r;
            }
        }
        return null;
    }

    private static java.time.Instant at(LocalDate day, String hhmm) {
        return ZonedDateTime.of(day, LocalTime.parse(hhmm), BusinessTime.ZONE).toInstant();
    }

    private void hours(String serviceId, LocalDate day, String from, String to, Integer serviceKm) {
        Map<String, Object> body = new HashMap<>(Map.of("date", day.toString(), "startTime", from, "endTime", to,
            "reason", "Parte en papel"));
        if (serviceKm != null) {
            body.put("serviceKm", serviceKm);
        }
        Res r = api.put("/api/v1/services/" + serviceId + "/execution", body, admin);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    private void authorizeServiceKm(String serviceId, double km) {
        for (JsonNode m : api.get("/api/v1/mileage?serviceId=" + serviceId, admin).node()) {
            if ("SERVICIO".equals(m.get("kind").asString())) {
                Res r = api.put("/api/v1/mileage/" + m.get("id").asString() + "/authorized", Map.of("km", km,
                    "reason", "Revisado", "version", m.get("version").asLong()), admin);
                assertThat(r.status()).as(r.body()).isEqualTo(200);
            }
        }
    }

    private String assigned(Home h, LocalDate day, String from, String to, String workerId) {
        Res r = api.post("/api/v1/services", Map.of("careRecipientId", h.recipientId, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", from, "endTime", to), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        String id = r.text("id");
        Res assign = api.post("/api/v1/services/" + id + "/assign", Map.of("workerId", workerId), admin);
        assertThat(assign.status()).as(assign.body()).isEqualTo(200);
        return id;
    }

    private Home home(String client) {
        String clientId = api.post("/api/v1/clients", Map.of("fullName", client + " " + UUID.randomUUID()
            .toString().substring(0, 4)), admin).text("id");
        String recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName",
            "Persona " + client, "address", "Calle Luna 5", "postalCode", "28004", "city", "Madrid"), admin)
            .node().get("recipients").get(0).get("id").asString();
        return new Home(clientId, recipientId);
    }

    private String worker(String name) {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String dni = n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
        return api.post("/api/v1/workers", Map.of("fullName", "Prueba " + name + " " + n, "taxId", dni), admin)
            .text("id");
    }
}
