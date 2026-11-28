package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.mileage.application.port.output.RoutingPort;
import com.somoscuidadores.pv.mileage.domain.model.Route;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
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
 * Fase 7 de extremo a extremo: fichaje, horas reales, km de desplazamiento por mapas, km durante el servicio,
 * km autorizados y tiempo de trayecto real en la agenda, con un proveedor de mapas simulado que puede fallar.
 * El reloj de la aplicación se controla para "vivir" la jornada del servicio.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + ExecutionMileageIT.ADMIN_PASSWORD,
    "app.routing.provider=prueba"
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(ExecutionMileageIT.TestBeans.class)
class ExecutionMileageIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final ZoneId MADRID = BusinessTime.ZONE;
    static final LocalDate DAY = LocalDate.now(MADRID).plusDays(3);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    // ------------------------------------------------------------------ dobles: reloj y proveedor de mapas

    static class MovableClock extends Clock {
        final AtomicReference<Instant> fixed = new AtomicReference<>();

        @Override
        public ZoneId getZone() {
            return MADRID;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            Instant f = fixed.get();
            return f == null ? Instant.now() : f;
        }
    }

    enum Mode { OK, FAIL }

    static class FakeRouting implements RoutingPort {
        volatile Mode mode = Mode.OK;
        volatile Duration duration = Duration.ofMinutes(25);

        @Override
        public Optional<Route> route(String originAddress, String destinationAddress) {
            if (mode == Mode.FAIL) {
                throw new RoutingUnavailableException("simulado: proveedor caído", null);
            }
            return Optional.of(new Route(new BigDecimal("12.40"), duration, "prueba"));
        }

        @Override
        public String name() {
            return "prueba";
        }
    }

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock();
        }

        @Bean
        FakeRouting fakeRouting() {
            return new FakeRouting();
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

    @Autowired
    FakeRouting routing;

    ApiClient api;
    String admin;
    String typeId;
    String homeA;
    String homeB;

    @BeforeEach
    void setUp() {
        clock.fixed.set(null);
        routing.mode = Mode.OK;
        routing.duration = Duration.ofMinutes(25);
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        homeA = recipient("Casa A", "Calle Luna 5");
        homeB = recipient("Casa B", "Calle Sol 9");
    }

    @Test
    void workerChecksInAndOutAndTravelKmAreCalculatedByTheProvider() {
        Worker w = worker("Fichaje");
        String first = assigned(homeA, "09:00", "10:00", w.id);
        String second = assigned(homeB, "11:00", "12:00", w.id);

        at("07:30");
        assertThat(checkIn(first, w, 422).body()).contains("fichaje-demasiado-pronto");
        at("08:55");
        assertThat(checkIn(first, w, 200).node().get("actualStart").isNull()).isFalse();
        at("10:02");
        assertThat(checkOut(first, w, Map.of(), 200).node().get("status").asString()).isEqualTo("REALIZADO");
        // El primero del día no tiene desplazamiento desde otro servicio
        assertThat(api.get("/api/v1/mileage?serviceId=" + first, admin).node().size()).isZero();

        at("10:58");
        checkIn(second, w, 200);
        at("12:10");
        checkOut(second, w, Map.of("note", "Acompañamiento al centro de salud", "serviceKm", 8.456), 200);

        Map<String, JsonNode> byKind = byKind(second);
        JsonNode travel = byKind.get("DESPLAZAMIENTO");
        assertThat(travel.get("status").asString()).isEqualTo("CALCULADO");
        assertThat(travel.get("kmCalculated").decimalValue()).isEqualByComparingTo("12.40");
        assertThat(travel.get("travelMinutes").asInt()).isEqualTo(25);
        assertThat(travel.get("routingProvider").asString()).isEqualTo("prueba");
        assertThat(travel.get("originAddress").asString()).startsWith("Calle Luna 5");
        assertThat(travel.get("billableToClient").asBoolean()).isFalse();
        assertThat(travel.get("effectiveKm").decimalValue()).isEqualByComparingTo("12.40");
        JsonNode during = byKind.get("SERVICIO");
        assertThat(during.get("status").asString()).isEqualTo("PENDIENTE");
        assertThat(during.get("kmDeclared").decimalValue()).isEqualByComparingTo("8.46");
        assertThat(during.get("billableToClient").asBoolean()).isTrue();
        assertThat(during.has("effectiveKm")).isFalse(); // null: pendiente de autorizar

        JsonNode s = api.get("/api/v1/services/" + second, admin).node();
        assertThat(s.get("status").asString()).isEqualTo("REALIZADO");
        assertThat(s.get("execution").get("actualMinutes").asLong()).isEqualTo(72);
        assertThat(s.get("execution").get("differenceMinutes").asLong()).isEqualTo(12);
        assertThat(s.get("execution").get("startSource").asString()).isEqualTo("TRABAJADOR");

        JsonNode agenda = api.get("/api/v1/workers/me/services?from=" + DAY + "&to=" + DAY, w.token).node();
        assertThat(agenda.size()).isEqualTo(2);
        assertThat(agenda.get(1).get("actualEnd").isNull()).isFalse();

        // Un servicio realizado no se cancela
        assertThat(api.post("/api/v1/services/" + second + "/cancel", Map.of("reason", "x"), admin).status())
            .isEqualTo(422);
    }

    @Test
    void whenTheProviderFailsKmStayPendingAndTheOfficeEntersThemManually() {
        routing.mode = Mode.FAIL;
        Worker w = worker("Sin mapas");
        String first = assigned(homeA, "09:00", "10:00", w.id);
        String second = assigned(homeB, "11:00", "12:00", w.id);
        at("13:00");

        Map<String, Object> hours = new HashMap<>(Map.of("date", DAY.toString(), "startTime", "09:00",
            "endTime", "10:05"));
        assertThat(api.put("/api/v1/services/" + first + "/execution", hours, admin).status()).isEqualTo(400);
        hours.put("reason", "Olvidó fichar");
        JsonNode done = api.put("/api/v1/services/" + first + "/execution", hours, admin).node();
        assertThat(done.get("status").asString()).isEqualTo("REALIZADO");
        assertThat(done.get("execution").get("startSource").asString()).isEqualTo("OFICINA");
        assertThat(api.put("/api/v1/services/" + second + "/execution", Map.of("date", DAY.toString(),
            "startTime", "11:00", "endTime", "12:00", "reason", "Parte en papel"), admin).status()).isEqualTo(200);

        JsonNode travel = byKind(second).get("DESPLAZAMIENTO");
        assertThat(travel.get("status").asString()).isEqualTo("PENDIENTE");
        assertThat(travel.get("calculationError").asString()).contains("no respondió");
        String id = travel.get("id").asString();

        // Sigue fallando: continúa pendiente, sin error para el usuario
        assertThat(api.post("/api/v1/mileage/" + id + "/recalculate", null, admin).node().get("status").asString())
            .isEqualTo("PENDIENTE");

        // El coordinador no puede fijar km (afecta a importes)
        String coord = coordinator();
        long version = api.get("/api/v1/mileage?serviceId=" + second, admin).node().get(0).get("version").asLong();
        assertThat(api.put("/api/v1/mileage/" + id + "/authorized", Map.of("km", 9.3, "reason", "x",
            "version", version), coord).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/mileage?status=PENDIENTE", coord).status()).isEqualTo(200);

        // Entrada manual de la oficina
        JsonNode auth = api.put("/api/v1/mileage/" + id + "/authorized", Map.of("km", 9.3,
            "reason", "Trayecto según el cuentakilómetros", "version", version), admin).node();
        assertThat(auth.get("status").asString()).isEqualTo("AUTORIZADO");
        assertThat(auth.get("effectiveKm").decimalValue()).isEqualByComparingTo("9.30");
        assertThat(api.put("/api/v1/mileage/" + id + "/authorized", Map.of("km", 10, "reason", "x",
            "version", version), admin).status()).isEqualTo(409); // versión antigua

        // El proveedor vuelve: se calcula, pero mandan los km autorizados
        routing.mode = Mode.OK;
        JsonNode recalculated = api.post("/api/v1/mileage/" + id + "/recalculate", null, admin).node();
        assertThat(recalculated.get("kmCalculated").decimalValue()).isEqualByComparingTo("12.40");
        assertThat(recalculated.get("effectiveKm").decimalValue()).isEqualByComparingTo("9.30");
        assertThat(api.post("/api/v1/mileage/" + id + "/recalculate", null, admin).body())
            .contains("km-ya-calculados");

        JsonNode billable = api.put("/api/v1/mileage/" + id + "/billable", Map.of("billable", true,
            "version", recalculated.get("version").asLong()), admin).node();
        assertThat(billable.get("billableToClient").asBoolean()).isTrue();

        // Última defensa: los km calculados no se pueden sobrescribir ni desde la base de datos
        assertThatThrownBy(() -> jdbc.update("update mileage_record set km_calculated = 1 where id = ?::uuid", id))
            .hasMessageContaining("km_calculated es inmutable");

        assertThat(api.get("/api/v1/services/" + first + "/history", admin).body())
            .contains("HORAS_REALES_REGISTRADAS", "Olvidó fichar");
    }

    @Test
    void agendaUsesRealTravelTimeAndFallsBackToTheFixedMarginWhenTheProviderFails() {
        routing.duration = Duration.ofMinutes(50); // + 10 min de margen = 60 min
        Worker w = worker("Trayecto");
        assigned(homeA, "09:00", "10:00", w.id);
        assertThat(assign(service(homeB, "10:45", "11:30"), w.id, 409).body())
            .contains("No le da tiempo a desplazarse", "necesita 60 min de trayecto");
        assign(service(homeB, "11:00", "12:00"), w.id, 200);

        routing.mode = Mode.FAIL; // margen fijo de 30 min
        Worker other = worker("Margen fijo");
        assigned(homeA, "14:00", "15:00", other.id);
        assertThat(assign(service(homeB, "15:20", "16:00"), other.id, 409).body()).contains("necesita 30 min");
        assign(service(homeB, "15:40", "16:30"), other.id, 200);
    }

    @Test
    void checkInRulesAndServicesWithRealHoursCannotBeChanged() {
        Worker w = worker("Reglas");
        Worker stranger = worker("Ajena");
        String s = assigned(homeA, "15:00", "16:00", w.id);
        long version = api.get("/api/v1/services/" + s, admin).node().get("version").asLong();

        at("14:30");
        assertThat(checkIn(s, stranger, 404).status()).isEqualTo(404);
        assertThat(checkOut(s, w, Map.of(), 422).body()).contains("sin-entrada");
        checkIn(s, w, 200);
        assertThat(checkIn(s, w, 422).body()).contains("entrada-ya-fichada");

        assertThat(api.post("/api/v1/services/" + s + "/unassign", Map.of(), admin).body())
            .contains("servicio-iniciado");
        assertThat(api.post("/api/v1/services/" + s + "/cancel", Map.of("reason", "x"), admin).body())
            .contains("servicio-iniciado");
        assertThat(api.put("/api/v1/services/" + s, Map.of("serviceTypeId", typeId, "date", DAY.toString(),
            "startTime", "15:30", "endTime", "16:30", "version", version), admin).body())
            .contains("servicio-iniciado");

        at("16:05");
        checkOut(s, w, Map.of(), 200);
        // La oficina corrige la entrada (fichó antes de llegar): queda auditado y la salida conserva su origen
        JsonNode fixed = api.put("/api/v1/services/" + s + "/execution", Map.of("date", DAY.toString(),
            "startTime", "15:00", "endTime", "16:05", "reason", "Fichó antes de llegar"), admin).node();
        assertThat(fixed.get("execution").get("startSource").asString()).isEqualTo("OFICINA");
        assertThat(fixed.get("execution").get("endSource").asString()).isEqualTo("TRABAJADOR");
        assertThat(fixed.get("execution").get("actualMinutes").asLong()).isEqualTo(65);
        assertThat(api.get("/api/v1/services/" + s + "/history", admin).body())
            .contains("HORAS_REALES_CORREGIDAS", "Fichó antes de llegar", "SALIDA_FICHADA", "ENTRADA_FICHADA");

        assertThat(api.put("/api/v1/services/" + s + "/execution", Map.of("date", DAY.toString(),
            "startTime", "15:00", "endTime", "17:00", "reason", "x"), admin).body()).contains("horas-en-futuro");
    }

    // ------------------------------------------------------------------ utilidades

    record Worker(String id, String name, String token) {
    }

    private void at(String hhmm) {
        clock.fixed.set(ZonedDateTime.of(DAY, LocalTime.parse(hhmm), MADRID).toInstant());
    }

    private Map<String, JsonNode> byKind(String serviceId) {
        Map<String, JsonNode> out = new HashMap<>();
        api.get("/api/v1/mileage?serviceId=" + serviceId, admin).node()
            .forEach(m -> out.put(m.get("kind").asString(), m));
        return out;
    }

    private Res checkIn(String serviceId, Worker w, int expected) {
        Res r = api.post("/api/v1/workers/me/services/" + serviceId + "/check-in", null, w.token);
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r;
    }

    private Res checkOut(String serviceId, Worker w, Map<String, Object> body, int expected) {
        Res r = api.post("/api/v1/workers/me/services/" + serviceId + "/check-out", body, w.token);
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r;
    }

    private String assigned(String recipientId, String from, String to, String workerId) {
        String id = service(recipientId, from, to);
        assign(id, workerId, 200);
        return id;
    }

    private Res assign(String serviceId, String workerId, int expected) {
        Res r = api.post("/api/v1/services/" + serviceId + "/assign", Map.of("workerId", workerId), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r;
    }

    private String recipient(String client, String address) {
        String clientId = api.post("/api/v1/clients", Map.of("fullName", client), admin).text("id");
        return api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName", "Persona " + client,
            "address", address, "postalCode", "28004", "city", "Madrid"), admin)
            .node().get("recipients").get(0).get("id").asString();
    }

    private String service(String recipientId, String from, String to) {
        Res r = api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", typeId,
            "date", DAY.toString(), "startTime", from, "endTime", to), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return r.text("id");
    }

    private String coordinator() {
        String email = "c-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        api.post("/api/v1/users", Map.of("email", email, "fullName", "Coordinación", "role", "COORDINADOR",
            "password", PWD), admin);
        return api.login(email, PWD);
    }

    private Worker worker(String name) {
        String email = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = "Prueba " + name + " " + email.substring(2, 6);
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String dni = n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni, "email", email), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        return new Worker(id, fullName, api.login(email, PWD));
    }
}
