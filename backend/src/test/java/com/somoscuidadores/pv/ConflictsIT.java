package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Fase 6 de extremo a extremo: solapes, desplazamiento, ausencias, disponibilidad, concurrencia y última defensa. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + ConflictsIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class ConflictsIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final LocalDate DAY = LocalDate.now(ZoneId.of("Europe/Madrid")).plusDays(3);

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
    String typeId;
    String homeA;
    String homeB;

    @BeforeEach
    void setUp() {
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        homeA = recipient("Casa A", "Calle Luna 5");
        homeB = recipient("Casa B", "Calle Sol 9");
    }

    @Test
    void directAssignmentIsRejectedOnOverlapOrMissingTravelTimeButAllowedAtSameAddress() {
        String w = worker("Solapes", true).id;
        assign(service(homeA, "09:00", "11:00"), w, 200);

        Res overlap = assign(service(homeB, "10:00", "12:00"), w, 409);
        assertThat(overlap.body()).contains("urn:pv:problem:conflicto-agenda", "Tiene otro servicio de 09:00 a 11:00");
        assertThat(overlap.node().get("conflictos").size()).isEqualTo(1);

        assertThat(assign(service(homeB, "11:15", "12:00"), w, 409).body()).contains("No le da tiempo a desplazarse");
        assign(service(homeB, "11:30", "12:30"), w, 200);
        assign(service(homeA, "08:00", "09:00"), w, 200); // misma casa, seguido
    }

    @Test
    void absencesBlockAssignmentsAndLaterAbsencesAppearAsConflicts() {
        Worker w = worker("Ausente", true);
        String before = service(homeA, "09:00", "10:00");
        assign(before, w.id, 200);

        api.post("/api/v1/workers/" + w.id + "/absences", Map.of("type", "BAJA_MEDICA",
            "startDate", DAY.toString(), "endDate", DAY.plusDays(2).toString()), admin);

        assertThat(assign(service(homeB, "16:00", "17:00"), w.id, 409).body()).contains("Está de ausencia (baja médica)");

        // El servicio asignado antes de la baja aparece como conflicto sobrevenido para reasignarlo
        JsonNode conflicts = api.get("/api/v1/services/conflicts?from=" + DAY + "&to=" + DAY, admin).node();
        assertThat(conflicts.toString()).contains(before, "baja médica", w.name);
    }

    @Test
    void candidatesShowWhoIsFreeWhoIsBusyAndWhoIsOutsideAvailability() {
        Worker busy = worker("Ocupada", true);
        Worker free = worker("Libre", true);
        Worker outside = worker("Mañanas", true);
        api.put("/api/v1/workers/" + outside.id + "/availability", List.of(
            Map.of("dayOfWeek", DAY.getDayOfWeek().getValue(), "start", "08:00", "end", "12:00")), admin);
        assign(service(homeA, "15:00", "17:00"), busy.id, 200);

        String target = service(homeB, "16:00", "18:00");
        Map<String, JsonNode> byName = new HashMap<>();
        api.get("/api/v1/services/" + target + "/candidates?q=" + "prueba", admin).node()
            .forEach(c -> byName.put(c.get("fullName").asString(), c.get("conflicts")));

        assertThat(byName.get(free.name)).isEmpty();
        assertThat(byName.get(busy.name).get(0).get("blocking").asBoolean()).isTrue();
        assertThat(byName.get(outside.name).get(0).get("kind").asString()).isEqualTo("FUERA_DE_DISPONIBILIDAD");
        assertThat(byName.get(outside.name).get(0).get("blocking").asBoolean()).isFalse();
        assign(target, outside.id, 200); // un aviso no impide asignar
    }

    @Test
    void offersAreCheckedWhenSentAndAgainWhenAccepted() {
        Worker w = worker("Propuestas", true);
        String offered = service(homeA, "10:00", "12:00");
        assertThat(api.post("/api/v1/services/" + offered + "/offer", Map.of("workerIds", List.of(w.id)), admin)
            .status()).isEqualTo(200);

        // Mientras decide, la oficina le asigna otro servicio a la misma hora: ya no puede aceptar
        assign(service(homeB, "11:00", "13:00"), w.id, 200);
        String proposal = api.get("/api/v1/workers/me/offers", w.token).node().get(0).get("assignmentId").asString();
        Res accept = api.post("/api/v1/workers/me/offers/" + proposal + "/accept", Map.of(), w.token);
        assertThat(accept.status()).isEqualTo(409);
        assertThat(accept.body()).contains("urn:pv:problem:conflicto-agenda");

        // Y no se le puede proponer un servicio que se solapa
        String another = service(homeA, "12:00", "13:00");
        assertThat(api.post("/api/v1/services/" + another + "/offer", Map.of("workerIds", List.of(w.id)), admin)
            .status()).isEqualTo(409);
    }

    @Test
    void reschedulingAnAssignedServiceIntoAConflictIsRejected() {
        Worker w = worker("Reprograma", true);
        assign(service(homeA, "09:00", "10:00"), w.id, 200);
        String second = service(homeB, "12:00", "13:00");
        JsonNode s = assign(second, w.id, 200).node();

        Map<String, Object> move = new HashMap<>(Map.of("serviceTypeId", typeId, "date", DAY.toString(),
            "startTime", "09:30", "endTime", "11:00", "version", s.get("version").asLong()));
        assertThat(api.put("/api/v1/services/" + second, move, admin).body()).contains("conflicto-agenda");
        move.put("startTime", "10:30");
        assertThat(api.put("/api/v1/services/" + second, move, admin).status()).isEqualTo(200);
    }

    @Test
    void concurrentAssignmentsOfOverlappingServicesToSameWorkerOnlyOneSucceeds() throws Exception {
        String w = worker("Concurrente", true).id;
        List<String> servicesIds = List.of(service(homeA, "14:00", "16:00"), service(homeB, "15:00", "17:00"),
            service(homeA, "14:30", "15:30"), service(homeB, "15:30", "16:30"));
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(servicesIds.size());
        List<Future<Integer>> results = new ArrayList<>();
        for (String id : servicesIds) {
            results.add(pool.submit(() -> {
                go.await();
                return api.post("/api/v1/services/" + id + "/assign", Map.of("workerId", w), admin).status();
            }));
        }
        go.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : results) {
            codes.add(f.get());
        }
        pool.shutdown();
        assertThat(codes).containsOnlyOnce(200).containsOnly(200, 409);
    }

    @Test
    void databaseRejectsOverlappingActiveAssignmentsAsLastDefense() {
        String w = worker("Defensa", false).id;
        String s1 = service(homeA, "09:00", "11:00");
        String s2 = service(homeB, "10:00", "12:00");
        assign(s1, w, 200);
        assertThatThrownBy(() -> jdbc.update("""
                insert into service_assignment (service_id, worker_id, source, status, service_range)
                select id, ?::uuid, 'DIRECTA', 'ACTIVA', tstzrange(scheduled_start, scheduled_end, '[)')
                from service where id = ?::uuid
                """, w, s2))
            .isInstanceOf(DataIntegrityViolationException.class)
            .hasMessageContaining("ex_worker_no_overlap");
    }

    // ------------------------------------------------------------------ utilidades

    record Worker(String id, String name, String token) {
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

    private Worker worker(String name, boolean withAccess) {
        String email = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = "Prueba " + name + " " + email.substring(2, 6);
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String dni = n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni, "email", email), admin)
            .text("id");
        if (!withAccess) {
            return new Worker(id, fullName, null);
        }
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        return new Worker(id, fullName, api.login(email, PWD));
    }
}
