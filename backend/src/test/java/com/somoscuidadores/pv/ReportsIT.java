package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import com.somoscuidadores.pv.support.MovableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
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
 * Fase 10: el panel y el informe de actividad cuadran con los datos reales de PostgreSQL. Cada cifra se compara con
 * el valor calculado a mano y, además, con una consulta SQL independiente de la del informe.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + ReportsIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(ReportsIT.TestBeans.class)
class ReportsIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final LocalDate ACTIVITY_DAY = LocalDate.parse("2027-05-10");   // lunes
    static final LocalDate DASHBOARD_DAY = LocalDate.parse("2027-06-14");  // lunes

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

    record Worker(String id, String name, String token) {
    }

    record Home(String clientId, String clientName, String recipientId) {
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
    }

    @Test
    void theActivityReportMatchesTheDatabase() {
        LocalDate d = ACTIVITY_DAY;
        Worker ana = worker("Ana");
        Worker beto = worker("Beto");
        Home x = home("Familia X");
        Home y = home("Familia Y");
        String s1 = assigned(x, d, "09:00", "11:00", ana);
        String s2 = assigned(y, d, "12:00", "13:00", beto);
        String s3 = assigned(x, d, "16:00", "18:00", ana);
        String s4 = service(y, d, "10:00", "11:00");
        String s5 = service(x, d, "19:00", "20:00");

        // s5: propuesta a Ana y Beto a las 08:00; Beto la rechaza a las 08:10 y Ana la acepta a las 08:30
        at(d, "08:00");
        ok(api.post("/api/v1/services/" + s5 + "/offer", Map.of("workerIds", List.of(ana.id, beto.id)), admin));
        at(d, "08:10");
        ok(api.post("/api/v1/workers/me/offers/" + offer(beto, s5) + "/reject", Map.of("note", "No puedo"), beto.token));
        at(d, "08:30");
        ok(api.post("/api/v1/workers/me/offers/" + offer(ana, s5) + "/accept", Map.of(), ana.token));
        // s1: Ana entra a las 09:05 (puntual) y sale a las 11:00 → 115 min
        at(d, "09:05");
        ok(api.post("/api/v1/workers/me/services/" + s1 + "/check-in", null, ana.token));
        at(d, "11:00");
        ok(api.post("/api/v1/workers/me/services/" + s1 + "/check-out", Map.of(), ana.token));
        // s4: cancelado con motivo
        ok(api.post("/api/v1/services/" + s4 + "/cancel", Map.of("reason", "Hospitalización"), admin));
        // s2: Beto entra a las 12:20 (20 min tarde) y sale a las 13:20 → 60 min
        at(d, "12:20");
        ok(api.post("/api/v1/workers/me/services/" + s2 + "/check-in", null, beto.token));
        at(d, "13:20");
        ok(api.post("/api/v1/workers/me/services/" + s2 + "/check-out", Map.of(), beto.token));
        // s3: la oficina registra 16:00–17:30 → 90 min
        at(d, "18:30");
        Map<String, Object> body = new HashMap<>(Map.of("date", d.toString(), "startTime", "16:00", "endTime", "17:30",
            "reason", "Parte en papel"));
        ok(api.put("/api/v1/services/" + s3 + "/execution", body, admin));

        JsonNode r = api.get("/api/v1/reports/activity?from=" + d + "&to=" + d, admin).node();
        JsonNode t = r.get("totals");
        // Valores calculados a mano
        assertThat(t.get("scheduled").asInt()).isEqualTo(4);
        assertThat(t.get("done").asInt()).isEqualTo(3);
        assertThat(t.get("pending").asInt()).isEqualTo(1);
        assertThat(t.get("cancelled").asInt()).isEqualTo(1);
        assertThat(t.get("plannedMinutes").asInt()).isEqualTo(300);  // 120 + 60 + 120
        assertThat(t.get("realMinutes").asInt()).isEqualTo(265);     // 115 + 60 + 90
        assertThat(t.get("withCheckIn").asInt()).isEqualTo(2);
        assertThat(t.get("punctual").asInt()).isEqualTo(1);
        assertThat(t.get("avgDelayMinutes").asInt()).isEqualTo(13); // (5 + 20) / 2 = 12,5 → 13
        assertThat(t.get("officeRecorded").asInt()).isEqualTo(1);
        assertThat(t.get("offersAccepted").asInt()).isEqualTo(1);
        assertThat(t.get("offersRejected").asInt()).isEqualTo(1);
        assertThat(t.get("avgAcceptMinutes").asInt()).isEqualTo(30);

        // Las mismas cifras con consultas independientes a PostgreSQL
        String range = " s.scheduled_start >= ?::timestamptz and s.scheduled_start < ?::timestamptz ";
        Object[] p = {at(d, "00:00").toString(), at(d.plusDays(1), "00:00").toString()};
        assertThat(t.get("done").asInt()).isEqualTo(sql("select count(*) from service s where s.status = 'REALIZADO' and" + range, p));
        assertThat(t.get("cancelled").asInt()).isEqualTo(sql("select count(*) from service s where s.status = 'CANCELADO' and" + range, p));
        assertThat(t.get("scheduled").asInt()).isEqualTo(sql("select count(*) from service s where s.status <> 'CANCELADO' and" + range, p));
        assertThat(t.get("realMinutes").asInt()).isEqualTo(sql("select sum(extract(epoch from e.actual_end - e.actual_start))::int / 60 "
            + "from service s join service_execution e on e.service_id = s.id where s.status = 'REALIZADO' and" + range, p));
        assertThat(t.get("officeRecorded").asInt()).isEqualTo(sql("select count(*) from service s join service_execution e on "
            + "e.service_id = s.id where e.start_source = 'OFICINA' and" + range, p));
        assertThat(t.get("offersRejected").asInt()).isEqualTo(sql("select count(*) from service_assignment a join service s on "
            + "s.id = a.service_id where a.status = 'RECHAZADA' and" + range, p));

        // Por día, trabajador, cliente, tipo y motivo
        JsonNode day = r.get("days").get(0);
        assertThat(r.get("days").size()).isEqualTo(1);
        assertThat(List.of(day.get("scheduled").asInt(), day.get("done").asInt(), day.get("cancelled").asInt(),
            day.get("realMinutes").asInt())).containsExactly(4, 3, 1, 265);
        JsonNode a = row(r.get("workers"), "workerId", ana.id);
        assertThat(List.of(a.get("done").asInt(), a.get("realMinutes").asInt(), a.get("withCheckIn").asInt(),
            a.get("punctual").asInt(), a.get("avgDelayMinutes").asInt(), a.get("offersAccepted").asInt(),
            a.get("offersRejected").asInt())).containsExactly(2, 205, 1, 1, 5, 1, 0);
        JsonNode b = row(r.get("workers"), "workerId", beto.id);
        assertThat(List.of(b.get("done").asInt(), b.get("realMinutes").asInt(), b.get("withCheckIn").asInt(),
            b.get("punctual").asInt(), b.get("avgDelayMinutes").asInt(), b.get("offersAccepted").asInt(),
            b.get("offersRejected").asInt())).containsExactly(1, 60, 1, 0, 20, 0, 1);
        JsonNode cx = row(r.get("clients"), "clientId", x.clientId);
        assertThat(List.of(cx.get("done").asInt(), cx.get("realMinutes").asInt(), cx.get("cancelled").asInt()))
            .containsExactly(2, 205, 0);
        JsonNode cy = row(r.get("clients"), "clientId", y.clientId);
        assertThat(List.of(cy.get("done").asInt(), cy.get("realMinutes").asInt(), cy.get("cancelled").asInt()))
            .containsExactly(1, 60, 1);
        assertThat(r.get("types").get(0).get("done").asInt()).isEqualTo(3);
        assertThat(r.get("cancelReasons").get(0).get("reason").asString()).isEqualTo("Hospitalización");
        assertThat(r.get("cancelReasons").get(0).get("count").asInt()).isEqualTo(1);

        // CSV para Excel
        Res csv = api.get("/api/v1/reports/activity.csv?from=" + d + "&to=" + d, admin);
        assertThat(csv.status()).isEqualTo(200);
        assertThat(csv.body()).startsWith("﻿").contains("Horas reales (realizados);4,42", "Hospitalización;1",
            ana.name + ";2;3,42;1;1;5;1;0");
        assertThat(api.get("/api/v1/reports/activity?from=2027-01-01&to=2028-02-01", admin).status()).isEqualTo(400);
    }

    @Test
    void theDashboardShowsTodayTheNextDaysAndWhatIsPending() {
        LocalDate d = DASHBOARD_DAY;
        Worker ana = worker("Ana");
        Worker beto = worker("Beto");
        Home x = home("Familia Panel");
        String t1 = assigned(x, d, "08:00", "09:00", ana);
        assigned(x, d, "12:00", "13:00", beto);                 // sin fichar a las 12:30
        String t3 = assigned(x, d, "12:10", "14:00", ana);     // en curso
        service(x, d, "15:00", "16:00");                        // sin asignar
        String t5 = service(x, d, "10:00", "11:00");            // cancelado
        String t6 = service(x, d.plusDays(2), "10:00", "11:00");
        ok(api.post("/api/v1/services/" + t6 + "/offer", Map.of("workerIds", List.of(beto.id)), admin));
        at(d, "07:55");
        ok(api.post("/api/v1/workers/me/services/" + t1 + "/check-in", null, ana.token));
        at(d, "09:00");
        ok(api.post("/api/v1/workers/me/services/" + t1 + "/check-out", Map.of("serviceKm", 5), ana.token));
        ok(api.post("/api/v1/services/" + t5 + "/cancel", Map.of("reason", "Sin necesidad"), admin));
        at(d, "12:10");
        ok(api.post("/api/v1/workers/me/services/" + t3 + "/check-in", null, ana.token));
        at(d, "12:30");

        JsonNode p = api.get("/api/v1/dashboard", admin).node();
        assertThat(p.get("date").asString()).isEqualTo(d.toString());
        JsonNode today = p.get("today");
        assertThat(List.of(today.get("total").asInt(), today.get("unassigned").asInt(), today.get("assigned").asInt(),
            today.get("inProgress").asInt(), today.get("done").asInt(), today.get("cancelled").asInt(),
            today.get("notCheckedIn").asInt())).containsExactly(4, 1, 1, 1, 1, 1, 1);
        assertThat(p.get("upcoming").get("unassigned").asInt()).isEqualTo(2);  // hoy a las 15:00 y el ofrecido
        assertThat(p.get("upcoming").get("openOffers").asInt()).isEqualTo(1);
        assertThat(p.get("reviews").get("kmPending").asInt()).isEqualTo(1);    // 5 km declarados sin revisar
        JsonNode month = p.get("month");
        assertThat(List.of(month.get("done").asInt(), month.get("realMinutes").asInt(), month.get("cancelled").asInt(),
            month.get("withCheckIn").asInt(), month.get("punctual").asInt())).containsExactly(1, 65, 1, 1, 1);
        JsonNode load = p.get("load");
        assertThat(load.size()).isEqualTo(14);
        assertThat(load.get(0).get("day").asString()).isEqualTo(d.toString());
        assertThat(List.of(load.get(0).get("assigned").asInt(), load.get(0).get("unassigned").asInt(),
            load.get(0).get("done").asInt())).containsExactly(2, 1, 1);
        assertThat(load.get(2).get("unassigned").asInt()).isEqualTo(1);
        assertThat(p.has("money")).isTrue();
        assertThat(p.get("money").get("receivable").decimalValue()).isNotNull();

        // La coordinación ve el panel y la actividad, pero no las cifras económicas
        String email = "c-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        api.post("/api/v1/users", Map.of("email", email, "fullName", "Coordinación", "role", "COORDINADOR",
            "password", PWD), admin);
        String coordinator = api.login(email, PWD);
        JsonNode cp = api.get("/api/v1/dashboard", coordinator).node();
        assertThat(cp.has("money")).isFalse();
        assertThat(api.get("/api/v1/reports/activity?from=" + d + "&to=" + d, coordinator).status()).isEqualTo(200);
        assertThat(api.get("/api/v1/reports/finance.csv?from=" + d + "&to=" + d, coordinator).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/dashboard", ana.token).status()).isEqualTo(403);
        Res financeCsv = api.get("/api/v1/reports/finance.csv?from=" + d + "&to=" + d, admin);
        assertThat(financeCsv.status()).isEqualTo(200);
        assertThat(financeCsv.body()).startsWith("﻿").contains("Informe económico", "Servicios realizados;1");
    }

    // ------------------------------------------------------------------ auxiliares

    private int sql(String query, Object... params) {
        Integer n = jdbc.queryForObject(query, Integer.class, params);
        return n == null ? 0 : n;
    }

    private static JsonNode row(JsonNode rows, String field, String id) {
        for (JsonNode r : rows) {
            if (id.equals(r.get(field).asString())) {
                return r;
            }
        }
        throw new AssertionError("Sin fila " + id);
    }

    private static void ok(Res r) {
        assertThat(r.status()).as(r.body()).isBetween(200, 204);
    }

    private Instant at(LocalDate day, String hhmm) {
        Instant i = ZonedDateTime.of(day, LocalTime.parse(hhmm), BusinessTime.ZONE).toInstant();
        clock.set(i);
        return i;
    }

    private String offer(Worker w, String serviceId) {
        for (JsonNode o : api.get("/api/v1/workers/me/offers", w.token).node()) {
            if (serviceId.equals(o.get("serviceId").asString())) {
                return o.get("assignmentId").asString();
            }
        }
        throw new AssertionError("Sin propuesta para " + w.name);
    }

    private String service(Home h, LocalDate day, String from, String to) {
        Res r = api.post("/api/v1/services", Map.of("careRecipientId", h.recipientId, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", from, "endTime", to), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return r.text("id");
    }

    private String assigned(Home h, LocalDate day, String from, String to, Worker w) {
        String id = service(h, day, from, to);
        ok(api.post("/api/v1/services/" + id + "/assign", Map.of("workerId", w.id), admin));
        return id;
    }

    private Home home(String name) {
        String fullName = name + " " + UUID.randomUUID().toString().substring(0, 4);
        String clientId = api.post("/api/v1/clients", Map.of("fullName", fullName), admin).text("id");
        String recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName",
            "Persona " + name, "address", "Calle Luna 5", "postalCode", "28004", "city", "Madrid"), admin)
            .node().get("recipients").get(0).get("id").asString();
        return new Home(clientId, fullName, recipientId);
    }

    private Worker worker(String name) {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String dni = n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
        String email = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = "Prueba " + name + " " + n;
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni, "email", email), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        return new Worker(id, fullName, api.login(email, PWD));
    }
}
