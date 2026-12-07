package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import com.somoscuidadores.pv.support.MovableClock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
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
 * Fase 12 — recorrido integral de una semana real con todos los módulos encadenados y cada persona con su propia
 * sesión: la coordinación da de alta y programa, las trabajadoras reciben avisos, aceptan y fichan desde su agenda, la
 * administración autoriza km, cobra al cliente y paga a las trabajadoras, y al final el informe de actividad, el
 * económico y el panel de inicio cuadran entre sí, con la base de datos y con el registro de auditoría.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + JourneyIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(JourneyIT.TestBeans.class)
class JourneyIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final LocalDate MONDAY = LocalDate.parse("2027-09-06");
    static final LocalDate TUESDAY = MONDAY.plusDays(1);
    static final LocalDate THURSDAY = MONDAY.plusDays(3);
    static final LocalDate SATURDAY = MONDAY.plusDays(5);
    static final LocalDate SUNDAY = MONDAY.plusDays(6);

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

    record Person(String id, String userId, String name, String email, String token) {
    }

    @Test
    void aWholeWeekFromSchedulingToCollectionAddsUpEverywhere() {
        api = new ApiClient(port, json);
        clock.set(at(MONDAY.minusDays(7), "09:00"));
        String admin = api.login("jefa@pv.test", ADMIN_PASSWORD);

        // ── 1. Alta: la administración crea la coordinación y la tarifa de las trabajadoras ─────────────────────
        String coordEmail = "coordinacion-" + UUID.randomUUID().toString().substring(0, 6) + "@pv.test";
        ok(api.post("/api/v1/users", Map.of("email", coordEmail, "fullName", "Coordinación Integral",
            "role", "COORDINADOR", "password", PWD), admin), 201);
        String coord = api.login(coordEmail, PWD);
        ok(api.post("/api/v1/rates", Map.of("party", "TRABAJADOR", "hourlyAmount", 12, "weekendHourlyAmount", 14,
            "perKmAmount", 0.25, "validFrom", "2027-01-01"), admin), 201);

        // La coordinación da de alta al cliente (contratante ≠ persona atendida) y a dos trabajadoras
        String clientId = ok(api.post("/api/v1/clients", Map.of("fullName", "Familia Integral"), coord), 201)
            .text("id");
        String recipientId = ok(api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName",
            "Doña Integral", "address", "Calle Luna 5", "postalCode", "28004", "city", "Madrid",
            "careNotes", "Diabetes: revisar glucosa"), coord), 201).node().get("recipients").get(0).get("id")
            .asString();
        Person ana = worker("Ana", coord, admin);
        Person berta = worker("Berta", coord, admin);
        // Conceder acceso a la app exige además gestionar usuarios: la coordinación no puede
        assertThat(api.post("/api/v1/workers/" + ana.id + "/access", Map.of("password", PWD), coord).status())
            .isEqualTo(403);
        String typeId = api.get("/api/v1/service-types", coord).node().get(0).get("id").asString();

        // ── 2. Programación de la semana ─────────────────────────────────────────────────────────────────────
        String s1 = service(coord, recipientId, typeId, TUESDAY, "10:00", "12:00");   // propuesta a las dos
        String s2 = service(coord, recipientId, typeId, SATURDAY, "10:00", "12:00");  // publicada a quien esté libre
        String s3 = service(coord, recipientId, typeId, THURSDAY, "16:00", "17:00");  // asignada y luego cancelada
        String s4 = service(coord, recipientId, typeId, TUESDAY, "11:00", "13:00");   // choca con s1

        ok(api.post("/api/v1/services/" + s1 + "/offer", Map.of("workerIds", List.of(ana.id, berta.id)), coord), 200);
        assertThat(kinds(ana)).contains("SERVICIO_DISPONIBLE");
        // Antes de tenerlo asignado, la propuesta no lleva datos de salud
        JsonNode anaOffer = offer(ana, s1);
        assertThat(anaOffer.toString()).doesNotContain("glucosa");
        ok(api.post("/api/v1/workers/me/offers/" + anaOffer.get("assignmentId").asString() + "/accept", Map.of(),
            ana.token), 200);
        // Berta llega tarde: ya no está disponible y se le avisa
        assertThat(api.get("/api/v1/workers/me/offers", berta.token).body()).doesNotContain(s1);
        assertThat(kinds(berta)).contains("SERVICIO_NO_DISPONIBLE");
        assertThat(kinds(coord)).contains("SERVICIO_ACEPTADO");

        // Ana no puede estar en dos sitios: s4 se rechaza por solape y se cancela como duplicado
        Res overlap = api.post("/api/v1/services/" + s4 + "/assign", Map.of("workerId", ana.id), coord);
        assertThat(overlap.status()).isEqualTo(409);
        assertThat(overlap.body()).contains("conflicto-agenda");
        ok(api.post("/api/v1/services/" + s4 + "/cancel", Map.of("reason", "Duplicado"), coord), 200);

        JsonNode published = ok(api.post("/api/v1/services/" + s2 + "/publish", null, coord), 200).node();
        assertThat(published.get("status").asString()).isEqualTo("OFERTADO");
        ok(api.post("/api/v1/workers/me/offers/" + offer(berta, s2).get("assignmentId").asString() + "/accept",
            Map.of(), berta.token), 200);
        assertThat(kinds(berta)).contains("SERVICIO_CONFIRMADO");

        ok(api.post("/api/v1/services/" + s3 + "/assign", Map.of("workerId", ana.id), coord), 200);
        ok(api.post("/api/v1/services/" + s3 + "/cancel", Map.of("reason", "Ingreso hospitalario"), coord), 200);
        assertThat(kinds(ana)).contains("SERVICIO_CANCELADO");

        // Cada trabajadora ve solo su agenda; Ana ve las notas de cuidado de lo suyo, sin ningún importe
        String anaAgenda = api.get("/api/v1/workers/me/services?from=" + MONDAY + "&to=" + SUNDAY, ana.token).body();
        assertThat(anaAgenda).contains(s1, "glucosa").doesNotContain(s2).doesNotContain(s3)
            .doesNotContain("hourlyAmount").doesNotContain("total");
        String bertaAgenda = api.get("/api/v1/workers/me/services?from=" + MONDAY + "&to=" + SUNDAY, berta.token)
            .body();
        assertThat(bertaAgenda).contains(s2).doesNotContain(s1);

        // ── 3. Ejecución: cada una ficha lo suyo, nunca lo ajeno ─────────────────────────────────────────────
        clock.set(at(TUESDAY, "10:00"));
        assertThat(api.post("/api/v1/workers/me/services/" + s1 + "/check-in", null, berta.token).status())
            .isIn(403, 404);
        ok(api.post("/api/v1/workers/me/services/" + s1 + "/check-in", null, ana.token), 200);
        clock.set(at(TUESDAY, "12:00"));
        ok(api.post("/api/v1/workers/me/services/" + s1 + "/check-out", Map.of("serviceKm", 6,
            "note", "Paseo y compra"), ana.token), 200);

        clock.set(at(SATURDAY, "10:12")); // 12 min tarde: no cuenta como puntual
        ok(api.post("/api/v1/workers/me/services/" + s2 + "/check-in", null, berta.token), 200);
        clock.set(at(SATURDAY, "12:12"));
        ok(api.post("/api/v1/workers/me/services/" + s2 + "/check-out", Map.of("serviceKm", 4), berta.token), 200);

        // ── 4. Km: la coordinación los ve, pero solo la administración los autoriza ───────────────────────────
        clock.set(at(MONDAY.plusDays(7), "09:00"));
        String m1 = serviceKmRecord(s1, coord);
        assertThat(api.put("/api/v1/mileage/" + m1 + "/authorized", Map.of("km", 6, "reason", "Revisado",
            "version", 0), coord).status()).isEqualTo(403);
        authorize(s1, 6, admin);
        authorize(s2, 4, admin);

        // ── 5. Dinero: cobro al cliente y pago a cada trabajadora, por separado y sin duplicados ─────────────
        // Cliente: 2 h × 24,20 + 6 km × 0,50 = 51,40 (martes) · 2 h × 31,19 + 4 km × 0,50 = 64,38 (sábado)
        JsonNode bill = settle("CLIENTE", clientId, admin);
        assertThat(bill.get("total").decimalValue()).isEqualByComparingTo("115.78");
        assertThat(api.post("/api/v1/settlements", Map.of("party", "CLIENTE", "partyId", clientId, "from",
            MONDAY.toString(), "to", SUNDAY.toString()), admin).status()).isEqualTo(422);
        JsonNode partial = ok(api.post("/api/v1/settlements/" + bill.get("id").asString() + "/payments", Map.of(
            "version", bill.get("version").asLong(), "amount", 50, "method", "TRANSFERENCIA", "paidOn",
            SUNDAY.toString()), admin), 200).node();
        assertThat(partial.get("outstanding").decimalValue()).isEqualByComparingTo("65.78");
        // Trabajadoras: Ana 2 h × 12 + 6 × 0,25 = 25,50 · Berta 2 h × 14 + 4 × 0,25 = 29,00
        for (Object[] w : new Object[][] {{ana, "25.50"}, {berta, "29.00"}}) {
            JsonNode s = settle("TRABAJADOR", ((Person) w[0]).id, admin);
            assertThat(s.get("total").decimalValue()).isEqualByComparingTo((String) w[1]);
            JsonNode paid = ok(api.post("/api/v1/settlements/" + s.get("id").asString() + "/payments", Map.of(
                "version", s.get("version").asLong(), "method", "TRANSFERENCIA"), admin), 200).node();
            assertThat(paid.get("status").asString()).isEqualTo("PAGADA");
        }
        // Nadie fuera de la administración ve dinero
        for (String token : List.of(coord, ana.token)) {
            assertThat(api.get("/api/v1/billing/services/" + s1, token).status()).isEqualTo(403);
            assertThat(api.get("/api/v1/settlements", token).status()).isEqualTo(403);
        }

        // ── 6. Informes: cuadran entre sí y con la base de datos ─────────────────────────────────────────────
        String period = "?from=" + MONDAY + "&to=" + SUNDAY;
        JsonNode activity = ok(api.get("/api/v1/reports/activity" + period, coord), 200).node().get("totals");
        assertThat(activity.get("scheduled").asInt()).isEqualTo(2);
        assertThat(activity.get("done").asInt()).isEqualTo(2);
        assertThat(activity.get("cancelled").asInt()).isEqualTo(2);
        assertThat(activity.get("plannedMinutes").asInt()).isEqualTo(240);
        assertThat(activity.get("realMinutes").asInt()).isEqualTo(240);
        assertThat(activity.get("withCheckIn").asInt()).isEqualTo(2);
        assertThat(activity.get("punctual").asInt()).isEqualTo(1);
        assertThat(activity.get("avgDelayMinutes").asInt()).isEqualTo(6);
        assertThat(activity.get("officeRecorded").asInt()).isZero();
        assertThat(activity.get("offersAccepted").asInt()).isEqualTo(2);
        assertThat(activity.get("offersRejected").asInt()).isZero();
        JsonNode reasons = api.get("/api/v1/reports/activity" + period, coord).node().get("cancelReasons");
        assertThat(reasons.toString()).contains("Duplicado", "Ingreso hospitalario");

        // Contra SQL independiente
        assertThat(sqlInt("select count(*) from service where status = 'REALIZADO' and scheduled_start >= ? "
            + "and scheduled_start < ?")).isEqualTo(activity.get("done").asInt());
        assertThat(sqlInt("select count(*) from service where status = 'CANCELADO' and scheduled_start >= ? "
            + "and scheduled_start < ?")).isEqualTo(activity.get("cancelled").asInt());
        assertThat(sqlInt("select coalesce(sum(extract(epoch from e.actual_end - e.actual_start) / 60), 0)::int "
            + "from service_execution e join service s on s.id = e.service_id where s.scheduled_start >= ? "
            + "and s.scheduled_start < ?")).isEqualTo(activity.get("realMinutes").asInt());

        JsonNode finance = ok(api.get("/api/v1/reports/finance" + period, admin), 200).node().get("totals");
        assertThat(finance.get("services").asInt()).isEqualTo(activity.get("done").asInt());
        assertThat(finance.get("income").decimalValue()).isEqualByComparingTo("115.78");
        assertThat(finance.get("cost").decimalValue()).isEqualByComparingTo("54.50");
        assertThat(finance.get("margin").decimalValue()).isEqualByComparingTo("61.28");
        assertThat(finance.get("clientKm").decimalValue()).isEqualByComparingTo("10");
        assertThat(finance.get("collected").decimalValue()).isEqualByComparingTo("50");
        assertThat(finance.get("provisional").asInt()).isZero();
        // El ingreso del informe es exactamente lo que quedó guardado en el cobro, y lo cobrado, lo pagado
        assertThat(sqlDecimal("select sum(total) from settlement where party = 'CLIENTE' and status <> 'ANULADA'"))
            .isEqualByComparingTo(finance.get("income").decimalValue());
        assertThat(sqlDecimal("select sum(p.amount) from settlement_payment p join settlement s on s.id = "
            + "p.settlement_id where s.party = 'CLIENTE'")).isEqualByComparingTo(finance.get("collected").decimalValue());
        // Lo cobrado se cuenta por la fecha del pago: la semana siguiente no tiene cobros
        assertThat(api.get("/api/v1/reports/finance?from=" + MONDAY.plusDays(7) + "&to=" + MONDAY.plusDays(7), admin)
            .node().get("totals").get("collected").decimalValue()).isEqualByComparingTo("0");
        assertThat(sqlDecimal("select sum(total) from settlement where party = 'TRABAJADOR' and status = 'PAGADA'"))
            .isEqualByComparingTo(finance.get("cost").decimalValue());

        // Panel del lunes siguiente (el mes de septiembre solo tiene esta semana)
        JsonNode dashboard = ok(api.get("/api/v1/dashboard", admin), 200).node();
        JsonNode month = dashboard.get("month");
        assertThat(month.get("done").asInt()).isEqualTo(activity.get("done").asInt());
        assertThat(month.get("realMinutes").asInt()).isEqualTo(activity.get("realMinutes").asInt());
        assertThat(month.get("cancelled").asInt()).isEqualTo(activity.get("cancelled").asInt());
        assertThat(month.get("punctual").asInt()).isEqualTo(activity.get("punctual").asInt());
        assertThat(dashboard.get("money").get("receivable").decimalValue()).isEqualByComparingTo("65.78");
        assertThat(dashboard.get("money").get("incomeMonth").decimalValue()).isEqualByComparingTo("115.78");
        assertThat(dashboard.get("reviews").get("kmPending").asInt()).isZero();
        assertThat(api.get("/api/v1/dashboard", coord).node().has("money")).isFalse();

        // Las descargas a Excel llevan las mismas cifras
        String financeCsv = ok(api.get("/api/v1/reports/finance.csv" + period, admin), 200).body();
        assertThat(financeCsv).contains("115,78", "61,28");
        String activityCsv = ok(api.get("/api/v1/reports/activity.csv" + period, coord), 200).body();
        assertThat(activityCsv).contains("Servicios programados;2", "Ingreso hospitalario");

        // ── 7. Avisos sin duplicados y auditoría completa ────────────────────────────────────────────────────
        assertThat(jdbc.queryForObject("select count(*) from (select recipient_user_id, kind, service_id "
            + "from notification where service_id is not null group by 1, 2, 3 having count(*) > 1) d", Integer.class))
            .as("ningún aviso repetido a la misma persona").isZero();
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isGreaterThan(5);
        List<String> s1Trail = jdbc.queryForList("select action from audit_log where entity_id = ? "
            + "order by occurred_at, id", String.class, s1);
        assertThat(s1Trail).containsSubsequence("SERVICIO_CREADO", "SERVICIO_PROPUESTO", "PROPUESTA_ACEPTADA",
            "ENTRADA_FICHADA", "SALIDA_FICHADA");
        assertThat(jdbc.queryForObject("select actor_user_id::text from audit_log where entity_id = ? and action = "
            + "'ENTRADA_FICHADA'", String.class, s1)).isEqualTo(ana.userId);
        assertThat(jdbc.queryForObject("select actor_user_id::text from audit_log where entity_id = ? and action = "
            + "'SERVICIO_CREADO'", String.class, s1)).isEqualTo(userId(coordEmail));
        List<String> actions = jdbc.queryForList("select distinct action from audit_log", String.class);
        assertThat(actions).contains("KM_AUTORIZADOS", "LIQUIDACION_CREADA", "LIQUIDACION_APROBADA",
            "PAGO_REGISTRADO", "LIQUIDACION_PAGADA", "SERVICIO_CANCELADO", "TRABAJADOR_ACCESO_CONCEDIDO");
    }

    // ------------------------------------------------------------------ auxiliares

    private static Instant at(LocalDate day, String hhmm) {
        return ZonedDateTime.of(day, LocalTime.parse(hhmm), BusinessTime.ZONE).toInstant();
    }

    private static Res ok(Res r, int expected) {
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r;
    }

    private Object[] period() {
        return new Object[] {java.sql.Timestamp.from(at(MONDAY, "00:00")),
            java.sql.Timestamp.from(at(SUNDAY.plusDays(1), "00:00"))};
    }

    private int sqlInt(String sql) {
        return jdbc.queryForObject(sql, Integer.class, period());
    }

    private BigDecimal sqlDecimal(String sql) {
        return jdbc.queryForObject(sql, BigDecimal.class);
    }

    private String userId(String email) {
        return jdbc.queryForObject("select id::text from app_user where email = ?", String.class, email);
    }

    private Person worker(String name, String coord, String admin) {
        String email = name.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 6) + "@pv.test";
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String dni = n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
        String fullName = name + " Integral";
        String id = ok(api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni, "email", email),
            coord), 201).text("id");
        ok(api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin), 200);
        return new Person(id, userId(email), fullName, email, api.login(email, PWD));
    }

    private String service(String token, String recipientId, String typeId, LocalDate day, String from, String to) {
        return ok(api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", from, "endTime", to), token), 201).text("id");
    }

    private JsonNode offer(Person w, String serviceId) {
        return StreamSupport.stream(api.get("/api/v1/workers/me/offers", w.token).node().spliterator(), false)
            .filter(o -> o.toString().contains(serviceId)).findFirst().orElseThrow();
    }

    private List<String> kinds(Person w) {
        return kinds(w.token);
    }

    private List<String> kinds(String token) {
        List<String> out = new ArrayList<>();
        api.get("/api/v1/notifications/me", token).node().forEach(n -> out.add(n.get("kind").asString()));
        return out;
    }

    private String serviceKmRecord(String serviceId, String token) {
        for (JsonNode m : api.get("/api/v1/mileage?serviceId=" + serviceId, token).node()) {
            if ("SERVICIO".equals(m.get("kind").asString())) {
                return m.get("id").asString();
            }
        }
        throw new AssertionError("sin km del servicio " + serviceId);
    }

    private void authorize(String serviceId, double km, String admin) {
        for (JsonNode m : api.get("/api/v1/mileage?serviceId=" + serviceId, admin).node()) {
            if ("SERVICIO".equals(m.get("kind").asString())) {
                ok(api.put("/api/v1/mileage/" + m.get("id").asString() + "/authorized", Map.of("km", km,
                    "reason", "Revisado", "version", m.get("version").asLong()), admin), 200);
            }
        }
    }

    private JsonNode settle(String party, String partyId, String admin) {
        JsonNode draft = ok(api.post("/api/v1/settlements", Map.of("party", party, "partyId", partyId,
            "from", MONDAY.toString(), "to", SUNDAY.toString()), admin), 201).node();
        return ok(api.post("/api/v1/settlements/" + draft.get("id").asString() + "/approve", Map.of("version",
            draft.get("version").asLong()), admin), 200).node();
    }
}
