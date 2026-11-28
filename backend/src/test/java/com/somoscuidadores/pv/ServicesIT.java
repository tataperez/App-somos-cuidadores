package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Fase 5 de extremo a extremo: servicios, asignación directa, propuestas, concurrencia, cancelación y agenda. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + ServicesIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class ServicesIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final LocalDate TOMORROW = LocalDate.now(ZoneId.of("Europe/Madrid")).plusDays(1);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    String admin;
    String recipientId;
    String typeId;

    @BeforeEach
    void setUp() {
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        String clientId = api.post("/api/v1/clients", Map.of("fullName", "Familia Pérez"), admin).text("id");
        recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName", "Dolores Pérez",
            "address", "Calle Luna 5", "postalCode", "28004", "city", "Madrid", "careNotes", "Hipertensión"), admin)
            .node().get("recipients").get(0).get("id").asString();
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
    }

    @Test
    void createsServiceWithMadridScheduleAndAddressSnapshot() {
        Res r = createService("22:00", "08:00");
        assertThat(r.status()).isEqualTo(201);
        JsonNode s = r.node();
        assertThat(s.get("status").asString()).isEqualTo("PENDIENTE");
        assertThat(s.get("overnight").asBoolean()).isTrue();
        assertThat(s.get("address").asString()).isEqualTo("Calle Luna 5, 28004 Madrid");
        assertThat(s.get("recipient").get("clientName").asString()).isEqualTo("Familia Pérez");

        Res past = api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", typeId,
            "date", TOMORROW.minusDays(3).toString(), "startTime", "09:00", "endTime", "10:00"), admin);
        assertThat(past.status()).isEqualTo(400);
        assertThat(past.body()).contains("urn:pv:problem:servicio-en-pasado");

        JsonNode page = api.get("/api/v1/services?from=" + TOMORROW + "&to=" + TOMORROW + "&q=dolores", admin).node();
        assertThat(page.get("totalElements").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void directAssignmentShowsInWorkerAgendaWithCareNotesAndCancellationRemovesIt() {
        Worker w = worker("Directa");
        String serviceId = createService("09:00", "13:00").text("id");

        Res assigned = api.post("/api/v1/services/" + serviceId + "/assign", Map.of("workerId", w.id), admin);
        assertThat(assigned.text("status")).isEqualTo("ASIGNADO");

        JsonNode agenda = api.get("/api/v1/workers/me/services", w.token).node();
        assertThat(agenda.size()).isEqualTo(1);
        assertThat(agenda.get(0).get("careNotes").asString()).isEqualTo("Hipertensión");
        assertThat(agenda.get(0).get("address").asString()).contains("Calle Luna 5");

        // Cancelar exige motivo, no borra y libera la agenda
        assertThat(api.post("/api/v1/services/" + serviceId + "/cancel", Map.of(), admin).status()).isEqualTo(400);
        Res cancelled = api.post("/api/v1/services/" + serviceId + "/cancel", Map.of("reason", "Ingreso hospitalario"),
            admin);
        assertThat(cancelled.text("status")).isEqualTo("CANCELADO");
        assertThat(cancelled.node().get("assignments").get(0).get("status").asString()).isEqualTo("ANULADA");
        assertThat(api.get("/api/v1/workers/me/services", w.token).node().size()).isZero();
        assertThat(api.get("/api/v1/services/" + serviceId, admin).status()).isEqualTo(200);
        assertThat(api.post("/api/v1/services/" + serviceId + "/assign", Map.of("workerId", w.id), admin).body())
            .contains("urn:pv:problem:estado-no-permite");

        List<String> history = new ArrayList<>();
        api.get("/api/v1/services/" + serviceId + "/history", admin).node()
            .forEach(e -> history.add(e.get("action").asString()));
        assertThat(history).containsExactly("SERVICIO_CREADO", "SERVICIO_ASIGNADO", "SERVICIO_CANCELADO");
    }

    @Test
    void offerToSeveralWorkersFirstAcceptWinsOthersAreWithdrawn() {
        Worker a = worker("Ana");
        Worker b = worker("Berta");
        String serviceId = createService("10:00", "12:00").text("id");

        Res offered = api.post("/api/v1/services/" + serviceId + "/offer", Map.of("workerIds", List.of(a.id, b.id)),
            admin);
        assertThat(offered.text("status")).isEqualTo("OFERTADO");

        JsonNode offerA = api.get("/api/v1/workers/me/offers", a.token).node().get(0);
        assertThat(offerA.has("careNotes")).isFalse(); // sin datos de salud hasta tenerlo asignado
        String proposalB = api.get("/api/v1/workers/me/offers", b.token).node().get(0).get("assignmentId").asString();

        Res accepted = api.post("/api/v1/workers/me/offers/" + offerA.get("assignmentId").asString() + "/accept",
            Map.of(), a.token);
        assertThat(accepted.status()).isEqualTo(200);
        assertThat(accepted.text("careNotes")).isEqualTo("Hipertensión");

        Res late = api.post("/api/v1/workers/me/offers/" + proposalB + "/accept", Map.of(), b.token);
        assertThat(late.status()).isEqualTo(409);
        assertThat(late.body()).contains("urn:pv:problem:oferta-no-disponible");
        assertThat(api.get("/api/v1/workers/me/offers", b.token).node().size()).isZero();

        JsonNode detail = api.get("/api/v1/services/" + serviceId, admin).node();
        assertThat(detail.get("status").asString()).isEqualTo("ASIGNADO");
        List<String> statuses = new ArrayList<>();
        detail.get("assignments").forEach(x -> statuses.add(x.get("workerName").asString() + ":" + x.get("status").asString()));
        assertThat(statuses).containsExactlyInAnyOrder(a.name + ":ACTIVA", b.name + ":RETIRADA");
    }

    @Test
    void concurrentAcceptancesOnlyOneWins() throws Exception {
        List<Worker> ws = List.of(worker("C1"), worker("C2"), worker("C3"), worker("C4"));
        String serviceId = createService("16:00", "18:00").text("id");
        api.post("/api/v1/services/" + serviceId + "/offer",
            Map.of("workerIds", ws.stream().map(w -> w.id).toList()), admin);

        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(ws.size());
        List<Future<Integer>> results = new ArrayList<>();
        for (Worker w : ws) {
            String proposal = api.get("/api/v1/workers/me/offers", w.token).node().get(0).get("assignmentId").asString();
            Callable<Integer> accept = () -> {
                go.await();
                return api.post("/api/v1/workers/me/offers/" + proposal + "/accept", Map.of(), w.token).status();
            };
            results.add(pool.submit(accept));
        }
        go.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : results) {
            codes.add(f.get());
        }
        pool.shutdown();

        assertThat(codes).containsOnlyOnce(200).containsOnly(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from service_assignment where service_id = ?::uuid and status = 'ACTIVA'",
            Integer.class, serviceId)).isEqualTo(1);
    }

    @Test
    void rejectingAllProposalsReturnsToPendingAndUnassignWorks() {
        Worker a = worker("Rechaza");
        String serviceId = createService("09:00", "10:00").text("id");
        api.post("/api/v1/services/" + serviceId + "/offer", Map.of("workerIds", List.of(a.id)), admin);
        String proposal = api.get("/api/v1/workers/me/offers", a.token).node().get(0).get("assignmentId").asString();

        assertThat(api.post("/api/v1/workers/me/offers/" + proposal + "/reject", Map.of("note", "Tengo médico"),
            a.token).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/services/" + serviceId, admin).text("status")).isEqualTo("PENDIENTE");

        api.post("/api/v1/services/" + serviceId + "/assign", Map.of("workerId", a.id), admin);
        Res unassigned = api.post("/api/v1/services/" + serviceId + "/unassign", Map.of("reason", "Cambio de turno"), admin);
        assertThat(unassigned.text("status")).isEqualTo("PENDIENTE");
        assertThat(api.get("/api/v1/workers/me/services", a.token).node().size()).isZero();
    }

    @Test
    void offersRequireAppAccessAndPermissionsAreEnforced() {
        String noAccess = api.post("/api/v1/workers", Map.of("fullName", "Sin Acceso", "taxId", dni()), admin).text("id");
        String serviceId = createService("11:00", "12:00").text("id");
        assertThat(api.post("/api/v1/services/" + serviceId + "/offer", Map.of("workerIds", List.of(noAccess)), admin)
            .body()).contains("urn:pv:problem:trabajador-sin-acceso");

        Worker w = worker("Permisos");
        assertThat(api.get("/api/v1/services", w.token).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/care-recipients?q=dolores", w.token).status()).isEqualTo(403);

        // Una propuesta ajena no existe para este trabajador
        Worker other = worker("Ajeno");
        api.post("/api/v1/services/" + serviceId + "/offer", Map.of("workerIds", List.of(other.id)), admin);
        String foreign = api.get("/api/v1/workers/me/offers", other.token).node().get(0).get("assignmentId").asString();
        assertThat(api.post("/api/v1/workers/me/offers/" + foreign + "/accept", Map.of(), w.token).status())
            .isEqualTo(404);

        JsonNode options = api.get("/api/v1/care-recipients?q=dolores", admin).node();
        assertThat(options.get(0).get("fullName").asString()).isEqualTo("Dolores Pérez");
        assertThat(options.get(0).has("careNotes")).isFalse();
    }

    @Test
    void optimisticLockingOnEdit() {
        JsonNode s = createService("09:00", "11:00").node();
        Map<String, Object> edit = new HashMap<>(Map.of("serviceTypeId", typeId, "date", TOMORROW.toString(),
            "startTime", "10:00", "endTime", "12:00", "version", s.get("version").asLong()));
        assertThat(api.put("/api/v1/services/" + s.get("id").asString(), edit, admin).status()).isEqualTo(200);
        // Reenviar lo mismo es idempotente; otro cambio con la versión antigua (otra pestaña) es un conflicto
        assertThat(api.put("/api/v1/services/" + s.get("id").asString(), edit, admin).status()).isEqualTo(200);
        edit.put("endTime", "13:00");
        Res stale = api.put("/api/v1/services/" + s.get("id").asString(), edit, admin);
        assertThat(stale.status()).isEqualTo(409);
        assertThat(stale.body()).contains("urn:pv:problem:modificacion-concurrente");
    }

    // ------------------------------------------------------------------ utilidades

    record Worker(String id, String name, String token) {
    }

    private Worker worker(String name) {
        String email = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = name + " " + email.substring(2, 6);
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni(), "email", email), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        return new Worker(id, fullName, api.login(email, PWD));
    }

    private Res createService(String from, String to) {
        return api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", typeId,
            "date", TOMORROW.toString(), "startTime", from, "endTime", to, "instructions", "Llamar al timbre 2ºB"),
            admin);
    }

    private static String dni() {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        return n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
    }
}
