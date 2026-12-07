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
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fase 12 — servicios nocturnos y cambios de hora de punta a punta (API → agenda → fichaje → cobro): la noche del
 * cambio de octubre dura una hora más y la de marzo una menos, y una noche de viernes a sábado se cobra la parte de
 * después de medianoche a precio de fin de semana.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + TimeEdgesIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(TimeEdgesIT.TestBeans.class)
class TimeEdgesIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final LocalDate OCTOBER_SATURDAY = LocalDate.parse("2027-10-30"); // la madrugada del 31 se atrasa 1 h
    static final LocalDate MARCH_SATURDAY = LocalDate.parse("2027-03-27");   // la madrugada del 28 se adelanta 1 h
    static final LocalDate FRIDAY = LocalDate.parse("2027-09-10");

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
    MovableClock clock;

    ApiClient api;
    String admin;
    String recipientId;
    String typeId;

    record Worker(String id, String token) {
    }

    @BeforeEach
    void setUp() {
        clock.set(null);
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        String clientId = api.post("/api/v1/clients", Map.of("fullName", "Noches " + UUID.randomUUID()), admin)
            .text("id");
        recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName", "Persona noche",
            "address", "Calle Luna 5", "postalCode", "28004", "city", "Madrid"), admin)
            .node().get("recipients").get(0).get("id").asString();
    }

    @Test
    void theOctoberNightLastsNineHoursFromPlanningToBilling() {
        Worker w = worker();
        String s = assigned(OCTOBER_SATURDAY, "22:00", "06:00", w);
        JsonNode detail = api.get("/api/v1/services/" + s, admin).node();
        assertThat(detail.get("durationMinutes").asLong()).isEqualTo(540);

        // La trabajadora ficha de verdad a través del cambio de hora
        clock.set(at(OCTOBER_SATURDAY, "22:00"));
        ok(api.post("/api/v1/workers/me/services/" + s + "/check-in", null, w.token));
        clock.set(at(OCTOBER_SATURDAY.plusDays(1), "06:00"));
        ok(api.post("/api/v1/workers/me/services/" + s + "/check-out", Map.of(), w.token));
        JsonNode execution = api.get("/api/v1/services/" + s, admin).node().get("execution");
        assertThat(execution.get("actualMinutes").asLong()).isEqualTo(540);
        assertThat(execution.get("differenceMinutes").asLong()).isZero();

        // Sábado y domingo: 9 h × 31,19 €
        JsonNode line = api.get("/api/v1/billing/services/" + s, admin).node().get("client").get("line");
        assertThat(line.get("minutes").asInt()).isEqualTo(540);
        assertThat(line.get("weekendMinutes").asInt()).isEqualTo(540);
        assertThat(line.get("total").decimalValue()).isEqualByComparingTo("280.71");

        // En la agenda de la trabajadora sale con su hora de reloj (22:00 → 06:00)
        String agenda = api.get("/api/v1/workers/me/services?from=" + OCTOBER_SATURDAY + "&to="
            + OCTOBER_SATURDAY.plusDays(1), w.token).body();
        assertThat(agenda).contains(s);
    }

    @Test
    void theMarchNightLastsSevenHours() {
        Worker w = worker();
        String s = assigned(MARCH_SATURDAY, "22:00", "06:00", w);
        assertThat(api.get("/api/v1/services/" + s, admin).node().get("durationMinutes").asLong()).isEqualTo(420);
        clock.set(at(MARCH_SATURDAY.plusDays(1), "07:00"));
        ok(api.put("/api/v1/services/" + s + "/execution", Map.of("date", MARCH_SATURDAY.toString(),
            "startTime", "22:00", "endTime", "06:00", "reason", "Parte en papel"), admin));
        JsonNode line = api.get("/api/v1/billing/services/" + s, admin).node().get("client").get("line");
        assertThat(line.get("minutes").asInt()).isEqualTo(420);
        assertThat(line.get("total").decimalValue()).isEqualByComparingTo("218.33"); // 7 × 31,19
    }

    @Test
    void aFridayNightIsBilledAtTheWeekendRateAfterMidnightAndBlocksTheNextMorning() {
        Worker w = worker();
        String s = assigned(FRIDAY, "22:00", "02:00", w);
        // La noche ocupa también la madrugada del sábado: no se puede asignar otro servicio a la 01:00
        String early = service(FRIDAY.plusDays(1), "01:00", "03:00");
        assertThat(api.post("/api/v1/services/" + early + "/assign", Map.of("workerId", w.id), admin).status())
            .isEqualTo(409);

        clock.set(at(FRIDAY.plusDays(1), "09:00"));
        ok(api.put("/api/v1/services/" + s + "/execution", Map.of("date", FRIDAY.toString(), "startTime", "22:00",
            "endTime", "02:00", "reason", "Parte en papel"), admin));
        JsonNode line = api.get("/api/v1/billing/services/" + s, admin).node().get("client").get("line");
        assertThat(line.get("minutes").asInt()).isEqualTo(240);
        assertThat(line.get("weekendMinutes").asInt()).isEqualTo(120);
        assertThat(line.get("total").decimalValue()).isEqualByComparingTo("110.78"); // 2 × 24,20 + 2 × 31,19

        // El informe de actividad lo cuenta en el día en que empieza (viernes)
        JsonNode days = api.get("/api/v1/reports/activity?from=" + FRIDAY + "&to=" + FRIDAY.plusDays(1), admin)
            .node().get("days");
        assertThat(days.get(0).get("day").asString()).isEqualTo(FRIDAY.toString());
        assertThat(days.get(0).get("done").asInt()).isEqualTo(1);
        assertThat(days.get(1).get("done").asInt()).isZero();
    }

    // ------------------------------------------------------------------ auxiliares

    private static Instant at(LocalDate day, String hhmm) {
        return ZonedDateTime.of(day, LocalTime.parse(hhmm), BusinessTime.ZONE).toInstant();
    }

    private static void ok(Res r) {
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    private Worker worker() {
        String email = "n-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String id = api.post("/api/v1/workers", Map.of("fullName", "Noche " + n, "taxId",
            n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23)), "email", email), admin).text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        return new Worker(id, api.login(email, PWD));
    }

    private String service(LocalDate day, String from, String to) {
        Res r = api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", from, "endTime", to), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return r.text("id");
    }

    private String assigned(LocalDate day, String from, String to, Worker w) {
        String id = service(day, from, to);
        ok(api.post("/api/v1/services/" + id + "/assign", Map.of("workerId", w.id), admin));
        return id;
    }
}
