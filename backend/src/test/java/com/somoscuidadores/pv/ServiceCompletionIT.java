package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.notifications.application.port.input.DeliverNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.output.EmailSender;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import com.somoscuidadores.pv.support.MovableClock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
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
 * Finalización de servicios desde el móvil: hora del servidor (o del móvil si fue sin conexión), un único aviso a la
 * oficina, correo al cliente solo con su consentimiento, reglas de seguridad y seguimiento en el panel.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + ServiceCompletionIT.ADMIN_PASSWORD,
    "app.public-url=https://app.pv.test"
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(ServiceCompletionIT.TestBeans.class)
class ServiceCompletionIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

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

        @Bean
        RecordingEmail recordingEmail() {
            return new RecordingEmail();
        }
    }

    /** Emisor de correo de prueba: guarda lo enviado. */
    static class RecordingEmail implements EmailSender {
        final List<String[]> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(String to, String subject, String text) {
            sent.add(new String[] {to, subject, text});
        }

        List<String[]> to(String email) {
            return sent.stream().filter(m -> m[0].equals(email)).toList();
        }
    }

    record Worker(String id, String name, String token) {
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
    RecordingEmail email;

    @Autowired
    DeliverNotificationsUseCase deliveries;

    ApiClient api;
    String admin;
    String typeId;
    LocalDate day;

    @BeforeEach
    void setUp() {
        clock.set(null);
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        // Cada prueba en un día distinto y lejano para no chocar con las demás
        day = LocalDate.now(BusinessTime.ZONE).plusDays(5 + (int) (Math.random() * 300));
        deliveries.deliverDue();
    }

    @Test
    void finishingRecordsTheServerTimeAndNotifiesTheOfficeAndTheConsentingClientOnce() {
        String clientEmail = "familia-" + UUID.randomUUID().toString().substring(0, 6) + "@pv.test";
        String recipient = recipient("Familia Avisada", clientEmail, true);
        String coordinator = coordinator();
        Worker w = worker("Final");
        String s = assigned(recipient, "10:00", "12:00", w.id);

        at("09:55");
        checkIn(s, w, Map.of(), 200);
        at("11:47");
        JsonNode done = checkOut(s, w, Map.of("note", "Todo bien"), 200).node();
        assertThat(done.get("status").asString()).isEqualTo("REALIZADO");
        assertThat(done.get("actualEnd").asString()).isEqualTo(instant("11:47"));

        // Pulsar otra vez: se impide (sin cambiar la hora ni repetir avisos)
        at("11:48");
        assertThat(checkOut(s, w, Map.of(), 422).body()).contains("salida-ya-fichada");
        assertThat(api.get("/api/v1/services/" + s, admin).node().get("execution").get("actualEnd").asString())
            .isEqualTo(instant("11:47"));

        // Oficina (administración y coordinación): un único aviso con trabajador, cliente, fecha, hora y servicio
        for (String token : List.of(admin, coordinator)) {
            List<JsonNode> notices = notices(token, "SERVICIO_FINALIZADO", s);
            assertThat(notices).hasSize(1);
            assertThat(notices.get(0).get("body").asString())
                .contains("El trabajador " + w.name + " ha completado el servicio de Persona Familia Avisada")
                .contains("el día " + day.format(DATE) + " a las 11:47")
                .contains("Duración real: 1 h 52 min")
                .contains("Servicio " + s.substring(0, 8).toUpperCase());
            assertThat(notices.get(0).get("link").asString()).isEqualTo("/panel/servicios/" + s);
        }

        // Cliente con consentimiento: un correo; la oficina no recibe correo por cada finalización
        deliveries.deliverDue();
        List<String[]> toClient = email.to(clientEmail);
        assertThat(toClient).hasSize(1);
        assertThat(toClient.get(0)[1]).isEqualTo("Servicio finalizado");
        assertThat(toClient.get(0)[2]).startsWith("Hola, Familia Avisada:")
            .contains(w.name + " ha finalizado el servicio de Persona Familia Avisada el día " + day.format(DATE)
                + " a las 11:47").contains("Inicio: 09:55").contains("Referencia del servicio: " + s.substring(0, 8).toUpperCase())
            .doesNotContain("Notas de cuidado");
        assertThat(email.to("jefa@pv.test")).noneMatch(m -> m[1].equals("Servicio finalizado"));

        // Auditoría: una sola finalización, del trabajador
        assertThat(jdbc.queryForObject("select count(*) from audit_log where action = 'SALIDA_FICHADA' and entity_id = ?",
            Integer.class, s)).isEqualTo(1);
    }

    @Test
    void aClientWithoutConsentGetsNoEmailAndConsentNeedsAnEmailAddress() {
        Res invalid = api.post("/api/v1/clients", Map.of("fullName", "Sin Correo", "notifyCompletionEmail", true), admin);
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.body()).contains("email-obligatorio-para-avisos");

        String clientEmail = "sin-aviso-" + UUID.randomUUID().toString().substring(0, 6) + "@pv.test";
        String recipient = recipient("Familia Sin Aviso", clientEmail, false);
        Worker w = worker("SinAviso");
        String s = assigned(recipient, "10:00", "11:00", w.id);
        at("10:00");
        checkIn(s, w, Map.of(), 200);
        at("10:59");
        checkOut(s, w, Map.of(), 200);
        deliveries.deliverDue();
        assertThat(email.to(clientEmail)).isEmpty();
        assertThat(notices(admin, "SERVICIO_FINALIZADO", s)).hasSize(1);
    }

    @Test
    void onlyTheAssignedWorkerCanFinishAndOfflineEventsKeepThePhoneTime() {
        String recipient = recipient("Familia Offline", null, false);
        Worker w = worker("Offline");
        Worker stranger = worker("Ajena");
        String s = assigned(recipient, "10:00", "12:00", w.id);

        // Otra trabajadora no puede fichar ni finalizar un servicio que no es suyo (no se revela que existe)
        at("10:05");
        assertThat(checkIn(s, stranger, Map.of(), 404).status()).isEqualTo(404);

        // Entrada sin conexión a las 09:58, recibida a las 10:20
        at("10:20");
        checkIn(s, w, Map.of("occurredAt", instant("09:58")), 200);
        // Finalización sin conexión a las 11:40, recibida a las 12:30 (ya sin cobertura en casa)
        at("12:30");
        assertThat(checkOut(s, stranger, Map.of(), 404).status()).isEqualTo(404);
        // Una hora del móvil en el futuro se rechaza: no se inventa la hora
        assertThat(checkOut(s, w, Map.of("occurredAt", instant("13:00")), 422).body()).contains("hora-en-futuro");
        checkOut(s, w, Map.of("occurredAt", instant("11:40")), 200);

        JsonNode e = api.get("/api/v1/services/" + s, admin).node().get("execution");
        assertThat(e.get("actualStart").asString()).isEqualTo(instant("09:58"));
        assertThat(e.get("startSyncedAt").asString()).isEqualTo(instant("10:20"));
        assertThat(e.get("actualEnd").asString()).isEqualTo(instant("11:40"));
        assertThat(e.get("endSyncedAt").asString()).isEqualTo(instant("12:30"));
        assertThat(e.get("actualMinutes").asLong()).isEqualTo(102);
        assertThat(notices(admin, "SERVICIO_FINALIZADO", s).get(0).get("body").asString())
            .contains("a las 11:40").contains("Registrado sin conexión; recibido a las 12:30");

        // La oficina puede corregir la hora con motivo; queda auditado
        JsonNode fixed = api.put("/api/v1/services/" + s + "/execution", Map.of("date", day.toString(),
            "startTime", "09:58", "endTime", "11:30", "reason", "La familia confirma las 11:30"), admin).node();
        assertThat(fixed.get("execution").get("endSource").asString()).isEqualTo("OFICINA");
        assertThat(fixed.get("execution").get("startSyncedAt").asString()).isEqualTo(instant("10:20"));
        assertThat(fixed.get("execution").has("endSyncedAt")).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from audit_log where action = 'HORAS_REALES_CORREGIDAS' "
            + "and entity_id = ?", Integer.class, s)).isEqualTo(1);
    }

    @Test
    void theOfficeFollowsServicesInProgressFinishedPendingAndOverdueWithoutClosingThem() {
        String recipient = recipient("Familia Seguimiento", null, false);
        Worker w = worker("Seguimiento");
        String finished = assigned(recipient, "09:00", "10:00", w.id);
        String neverStarted = assigned(recipient, "10:30", "11:00", w.id);
        String startedNotFinished = assigned(recipient, "11:30", "12:00", w.id);
        String inProgress = assigned(recipient, "12:30", "14:00", w.id);
        String pending = assigned(recipient, "18:00", "19:00", w.id);

        at("09:00");
        checkIn(finished, w, Map.of(), 200);
        at("09:58");
        checkOut(finished, w, Map.of(), 200);
        at("11:35");
        checkIn(startedNotFinished, w, Map.of(), 200);
        at("12:35");
        checkIn(inProgress, w, Map.of(), 200);
        at("13:00");

        assertThat(phase("PENDIENTE_INICIO", w)).containsExactly(pending);
        assertThat(phase("EN_CURSO", w)).containsExactly(inProgress);
        assertThat(phase("FINALIZADO", w)).containsExactly(finished);
        assertThat(phase("SIN_FINALIZAR", w)).containsExactly(neverStarted, startedNotFinished);

        Map<String, JsonNode> all = new HashMap<>();
        api.get("/api/v1/services?from=" + day + "&to=" + day + "&workerId=" + w.id, admin).node().get("content")
            .forEach(n -> all.put(n.get("id").asString(), n));
        assertThat(all.get(startedNotFinished).get("overdue").asBoolean()).isTrue();
        assertThat(all.get(startedNotFinished).get("actualStart").asString()).isEqualTo(instant("11:35"));
        assertThat(all.get(startedNotFinished).has("actualEnd")).isFalse();
        assertThat(all.get(startedNotFinished).get("status").asString()).isEqualTo("ASIGNADO"); // nunca se cierra solo
        assertThat(all.get(finished).get("overdue").asBoolean()).isFalse();
        assertThat(all.get(finished).get("actualMinutes").asLong()).isEqualTo(58);
        assertThat(all.get(inProgress).get("overdue").asBoolean()).isFalse();
    }

    @Test
    void anOpenEndedServiceHasNoEndTimeTheWorkerFinishesItAndRealHoursArePaidAndBilled() {
        String recipient = recipient("Familia Fin Abierto", null, false);
        Worker w = worker("FinAbierto");
        // Solo hora de recogida: 3 h estimadas para planificar
        Res created = api.post("/api/v1/services", Map.of("careRecipientId", recipient, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", "10:00", "estimatedMinutes", 180), admin);
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode svc = created.node();
        assertThat(svc.get("endOpen").asBoolean()).isTrue();
        assertThat(svc.get("durationMinutes").asLong()).isEqualTo(180);
        String s = svc.get("id").asString();
        assertThat(api.post("/api/v1/services/" + s + "/assign", Map.of("workerId", w.id), admin).status()).isEqualTo(200);
        // La planificación respeta la estimación: otro servicio solapado con ella no se le puede asignar
        Res clash = api.post("/api/v1/services", Map.of("careRecipientId", recipient, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", "12:00", "endTime", "13:00"), admin);
        assertThat(api.post("/api/v1/services/" + clash.text("id") + "/assign", Map.of("workerId", w.id), admin).status())
            .isEqualTo(409);

        // Dura más de lo estimado: la trabajadora finaliza a las 14:20 y esa es la hora que cuenta
        at("09:58");
        checkIn(s, w, Map.of(), 200);
        at("14:20");
        checkOut(s, w, Map.of(), 200);
        JsonNode done = api.get("/api/v1/services/" + s, admin).node();
        assertThat(done.get("status").asString()).isEqualTo("REALIZADO");
        assertThat(done.get("execution").get("actualMinutes").asLong()).isEqualTo(262);

        // Pago a la trabajadora y cobro al cliente por horas reales (al cuarto de hora más cercano: 262 → 255)
        JsonNode settlement = api.post("/api/v1/settlements", Map.of("party", "TRABAJADOR", "partyId", w.id,
            "from", day.toString(), "to", day.toString()), admin).node();
        assertThat(settlement.get("lines").get(0).get("minutes").asInt()).isEqualTo(255);
        String clientId = api.get("/api/v1/services/" + s, admin).node().get("recipient").get("clientId").asString();
        JsonNode charge = api.post("/api/v1/settlements", Map.of("party", "CLIENTE", "partyId", clientId,
            "from", day.toString(), "to", day.toString()), admin).node();
        assertThat(charge.get("lines").get(0).get("minutes").asInt()).isEqualTo(255);
    }

    @Test
    void theWorkerTravelsWithGpsArrivesAndTheOfficeSeesTimesAndControlKm() {
        String recipient = recipient("Familia Desplazamiento", null, false);
        Worker w = worker("Desplazamiento");
        Worker stranger = worker("AjenaGps");
        Res created = api.post("/api/v1/services", Map.of("careRecipientId", recipient, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", "10:00"), admin);
        String s = created.text("id");
        api.post("/api/v1/services/" + s + "/assign", Map.of("workerId", w.id), admin);
        String travel = "/api/v1/workers/me/services/" + s + "/travel/";

        // Sin aceptar el aviso de geolocalización no se usa la ubicación
        at("09:20");
        Map<String, Object> bilbao = Map.of("lat", 43.2630, "lng", -2.9350, "accuracy", 8);
        assertThat(api.post(travel + "start", bilbao, w.token).body()).contains("aviso-ubicacion-pendiente");
        assertThat(api.get("/api/v1/workers/me/location-notice", w.token).node().has("acceptedAt")).isFalse();
        assertThat(api.post("/api/v1/workers/me/location-notice", null, w.token).node().get("version").asString())
            .isEqualTo("2026-12");
        assertThat(api.post("/api/v1/workers/me/location-notice", null, stranger.token).status()).isEqualTo(200);

        // Solo la trabajadora asignada; otra recibe 404 (no se revela que existe)
        assertThat(api.post(travel + "start", bilbao, stranger.token).status()).isEqualTo(404);
        JsonNode started = api.post(travel + "start", bilbao, w.token).node();
        assertThat(started.get("startedAt").asString()).isEqualTo(instant("09:20"));
        assertThat(api.post(travel + "start", bilbao, w.token).body()).contains("desplazamiento-ya-iniciado");

        // Puntos cada 30 s hacia el este (100 m cada vez), uno impreciso y un salto imposible
        double step = 100 / (111_320 * Math.cos(Math.toRadians(43.2630)));
        java.util.List<Map<String, Object>> points = new java.util.ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            points.add(Map.of("at", java.time.Instant.parse(instant("09:20")).plusSeconds(30L * i).toString(),
                "lat", 43.2630, "lng", -2.9350 + i * step, "accuracy", 10));
        }
        points.add(Map.of("at", java.time.Instant.parse(instant("09:20")).plusSeconds(905).toString(),
            "lat", 43.2630, "lng", -2.9350 + 31 * step, "accuracy", 400));
        points.add(Map.of("at", java.time.Instant.parse(instant("09:20")).plusSeconds(910).toString(),
            "lat", 43.40, "lng", -2.50, "accuracy", 5));
        at("09:36");
        JsonNode afterPoints = api.post(travel + "points", Map.of("points", points), w.token).node();
        assertThat(afterPoints.get("gpsKm").decimalValue().doubleValue()).isBetween(2.95, 3.05);
        assertThat(afterPoints.get("gpsRejected").asInt()).isEqualTo(2);

        // He llegado a las 09:40: último punto a las 09:35, más de 3 min sin señal → se marca el tramo
        // He llegado: hora del servidor, aviso a la oficina con el desplazamiento
        at("09:40");
        JsonNode arrived = api.post(travel + "arrive", Map.of("lat", 43.2630, "lng", -2.9350 + 31 * step, "accuracy", 6),
            w.token).node();
        assertThat(arrived.get("arrivedAt").asString()).isEqualTo(instant("09:40"));
        assertThat(arrived.get("travelMinutes").asLong()).isEqualTo(20);
        assertThat(api.post(travel + "arrive", Map.of(), w.token).body()).contains("llegada-ya-registrada");
        assertThat(notices(admin, "SERVICIO_LLEGADA", s).get(0).get("body").asString())
            .contains("ha llegado al servicio de Persona Familia Desplazamiento a las 09:40")
            .contains("Desplazamiento: 20 min, 3,1 km por GPS (control, con tramos sin señal)");

        // Fichar entrada y finalizar: el resumen a la oficina incluye el desplazamiento
        at("09:55");
        checkIn(s, w, Map.of(), 200);
        at("11:05");
        checkOut(s, w, Map.of(), 200);
        assertThat(notices(admin, "SERVICIO_FINALIZADO", s).get(0).get("body").asString())
            .contains("Desplazamiento: 20 min, 3,1 km por GPS (control, con tramos sin señal)");
        JsonNode detail = api.get("/api/v1/services/" + s, admin).node();
        assertThat(detail.get("travel").get("gpsPoints").asInt()).isEqualTo(32);
        assertThat(detail.get("travel").get("startedAt").asString()).isEqualTo(instant("09:20"));
        JsonNode agenda = api.get("/api/v1/workers/me/services?from=" + day + "&to=" + day, w.token).node().get(0);
        assertThat(agenda.get("arrivedAt").asString()).isEqualTo(instant("09:40"));
        assertThat(jdbc.queryForObject("select count(*) from travel_point where service_id = ?::uuid", Integer.class, s))
            .isEqualTo(32); // salida + 30 del trayecto + llegada
    }

    // ------------------------------------------------------------------ auxiliares

    private List<String> phase(String phase, Worker w) {
        List<String> ids = new ArrayList<>();
        api.get("/api/v1/services?from=" + day + "&to=" + day + "&workerId=" + w.id + "&phase=" + phase, admin)
            .node().get("content").forEach(n -> ids.add(n.get("id").asString()));
        return ids;
    }

    private List<JsonNode> notices(String token, String kind, String serviceId) {
        List<JsonNode> out = new ArrayList<>();
        api.get("/api/v1/notifications/me?limit=100", token).node().forEach(n -> {
            if (kind.equals(n.get("kind").asString()) && n.has("serviceId")
                && serviceId.equals(n.get("serviceId").asString())) {
                out.add(n);
            }
        });
        return out;
    }

    private String instant(String hhmm) {
        return ZonedDateTime.of(day, LocalTime.parse(hhmm), BusinessTime.ZONE).toInstant().toString();
    }

    private void at(String hhmm) {
        clock.set(ZonedDateTime.of(day, LocalTime.parse(hhmm), BusinessTime.ZONE).toInstant());
    }

    private Res checkIn(String serviceId, Worker w, Map<String, Object> body, int expected) {
        Res r = api.post("/api/v1/workers/me/services/" + serviceId + "/check-in", body, w.token);
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r;
    }

    private Res checkOut(String serviceId, Worker w, Map<String, Object> body, int expected) {
        Res r = api.post("/api/v1/workers/me/services/" + serviceId + "/check-out", body, w.token);
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r;
    }

    private String assigned(String recipientId, String from, String to, String workerId) {
        Res created = api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", typeId,
            "date", day.toString(), "startTime", from, "endTime", to), admin);
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String id = created.text("id");
        Res assigned = api.post("/api/v1/services/" + id + "/assign", Map.of("workerId", workerId), admin);
        assertThat(assigned.status()).as(assigned.body()).isEqualTo(200);
        return id;
    }

    private String recipient(String client, String clientEmail, boolean notify) {
        Map<String, Object> body = new HashMap<>(Map.of("fullName", client, "notifyCompletionEmail", notify));
        if (clientEmail != null) {
            body.put("email", clientEmail);
        }
        Res c = api.post("/api/v1/clients", body, admin);
        assertThat(c.status()).as(c.body()).isEqualTo(201);
        return api.post("/api/v1/clients/" + c.text("id") + "/recipients", Map.of("fullName", "Persona " + client,
            "address", "Calle Luna 5", "postalCode", "28004", "city", "Madrid", "careNotes", "Notas de cuidado privadas"),
            admin).node().get("recipients").get(0).get("id").asString();
    }

    private String coordinator() {
        String mail = "c-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        api.post("/api/v1/users", Map.of("email", mail, "fullName", "Coordinación", "role", "COORDINADOR",
            "password", PWD), admin);
        return api.login(mail, PWD);
    }

    private Worker worker(String name) {
        String mail = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = "Prueba " + name + " " + mail.substring(2, 6);
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String dni = n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni, "email", mail), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        return new Worker(id, fullName, api.login(mail, PWD));
    }
}
