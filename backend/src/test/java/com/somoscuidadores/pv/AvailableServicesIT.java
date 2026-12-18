package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.StreamSupport;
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

/**
 * «Asignación exclusiva de servicios a trabajadores»: los 6 escenarios de la especificación, de extremo a extremo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + AvailableServicesIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class AvailableServicesIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final LocalDate DAY = LocalDate.now(ZoneId.of("Europe/Madrid")).plusDays(4);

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
    String recipientId;

    @BeforeEach
    void setUp() {
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        String clientId = api.post("/api/v1/clients", Map.of("fullName", "Familia Disponible"), admin).text("id");
        recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName", "Dolores Disponible",
            "address", "Calle Luna 5", "postalCode", "28004", "city", "Madrid"), admin)
            .node().get("recipients").get(0).get("id").asString();
    }

    @Test
    void publishAcceptRejectNotifyAndConsult() {
        String coordinator = coordinator();
        Worker ana = worker("Ana");
        Worker beto = worker("Beto");
        Worker busy = worker("Ocupada");
        String noAccess = api.post("/api/v1/workers", Map.of("fullName", "Sin acceso " + UUID.randomUUID(),
            "taxId", dni()), admin).text("id");
        assign(service("09:00", "13:00"), busy.id); // ya tiene un servicio a esa hora

        // Escenario 1: se publica → DISPONIBLE (OFERTADO), avisos y aparece en la lista de cada disponible
        String s = service("10:00", "12:00");
        JsonNode published = api.post("/api/v1/services/" + s + "/publish", null, admin).node();
        assertThat(published.get("status").asString()).isEqualTo("OFERTADO");
        List<String> proposedTo = StreamSupport.stream(published.get("assignments").spliterator(), false)
            .map(a -> a.get("workerId").asString()).toList();
        assertThat(proposedTo).contains(ana.id, beto.id).doesNotContain(busy.id, noAccess);
        for (Worker w : List.of(ana, beto)) {
            assertThat(notice(w.token, "SERVICIO_DISPONIBLE", s)).isNotNull();
            assertThat(offerIds(w)).contains(s);
        }
        assertThat(notice(busy.token, "SERVICIO_DISPONIBLE", s)).isNull();
        assertThat(api.get("/api/v1/notifications/me/unread-count", ana.token).node().get("unread").asLong())
            .isGreaterThanOrEqualTo(1);

        // Volver a publicar no duplica propuestas ni avisos
        api.post("/api/v1/services/" + s + "/publish", null, admin);
        assertThat(jdbc.queryForObject("select count(*) from notification n join app_user u on u.id = "
            + "n.recipient_user_id where n.service_id = ?::uuid and n.kind = 'SERVICIO_DISPONIBLE' and u.email = ?",
            Integer.class, s, ana.email)).isEqualTo(1);

        // Escenario 2: Ana acepta → ASIGNADO a Ana, confirmación para ella y aviso a la oficina con su nombre
        Res accepted = api.post("/api/v1/workers/me/offers/" + offerId(ana, s) + "/accept", Map.of(), ana.token);
        assertThat(accepted.status()).as(accepted.body()).isEqualTo(200);
        assertThat(notice(ana.token, "SERVICIO_CONFIRMADO", s).get("body").asString()).contains("El servicio es tuyo");
        for (String office : List.of(admin, coordinator)) {
            JsonNode n = notice(office, "SERVICIO_ACEPTADO", s);
            assertThat(n.get("title").asString()).isEqualTo(ana.name + " ha aceptado un servicio");
            assertThat(n.get("link").asString()).isEqualTo("/panel/servicios/" + s);
        }

        // Escenario 3: Beto intenta aceptar después → rechazado, se le informa y ya no lo ve como disponible
        String betoOffer = jdbc.queryForObject("select id::text from service_assignment where service_id = ?::uuid "
            + "and worker_id = ?::uuid", String.class, s, beto.id);
        Res late = api.post("/api/v1/workers/me/offers/" + betoOffer + "/accept", Map.of(), beto.token);
        assertThat(late.status()).isEqualTo(409);
        assertThat(late.body()).contains("acaba de ser asignado a otro trabajador");
        assertThat(offerIds(beto)).doesNotContain(s);

        // Escenario 5: Beto recibe la actualización de que ya no está disponible
        assertThat(notice(beto.token, "SERVICIO_NO_DISPONIBLE", s).get("body").asString())
            .contains("este servicio acaba de ser asignado a otro trabajador");

        // Escenario 6: la oficina ve quién lo aceptó, cuándo y el estado
        JsonNode detail = api.get("/api/v1/services/" + s, admin).node();
        assertThat(detail.get("status").asString()).isEqualTo("ASIGNADO");
        JsonNode active = StreamSupport.stream(detail.get("assignments").spliterator(), false)
            .filter(a -> "ACTIVA".equals(a.get("status").asString())).findFirst().orElseThrow();
        assertThat(active.get("workerName").asString()).isEqualTo(ana.name);
        assertThat(active.get("source").asString()).isEqualTo("OFERTA");
        assertThat(active.get("respondedAt").isNull()).isFalse();

        // Los avisos son personales: marcar leído uno ajeno → 404; marcar todos deja el contador a 0
        String anaNotice = notice(ana.token, "SERVICIO_CONFIRMADO", s).get("id").asString();
        assertThat(api.post("/api/v1/notifications/me/" + anaNotice + "/read", null, beto.token).status())
            .isEqualTo(404);
        assertThat(api.post("/api/v1/notifications/me/read-all", null, ana.token).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/notifications/me/unread-count", ana.token).node().get("unread").asLong())
            .isZero();
    }

    @Test
    void twoWorkersAcceptingAtTheSameTimeOnlyOneGetsIt() throws Exception {
        List<Worker> team = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            team.add(worker("Simultánea " + i));
        }
        String s = service("16:00", "18:00");
        api.post("/api/v1/services/" + s + "/publish", null, admin);
        List<String> offers = new ArrayList<>();
        for (Worker w : team) {
            offers.add(offerId(w, s));
        }
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(team.size());
        List<Future<Res>> results = new ArrayList<>();
        for (int i = 0; i < team.size(); i++) {
            Worker w = team.get(i);
            String offer = offers.get(i);
            results.add(pool.submit(() -> {
                go.await();
                return api.post("/api/v1/workers/me/offers/" + offer + "/accept", Map.of(), w.token);
            }));
        }
        go.countDown();
        List<Res> responses = new ArrayList<>();
        for (Future<Res> f : results) {
            responses.add(f.get());
        }
        pool.shutdown();
        assertThat(responses.stream().filter(r -> r.status() == 200)).hasSize(1);
        assertThat(responses.stream().filter(r -> r.status() == 409))
            .hasSize(team.size() - 1)
            .allSatisfy(r -> assertThat(r.body()).contains("acaba de ser asignado a otro trabajador"));
        assertThat(jdbc.queryForObject("select count(*) from service_assignment where service_id = ?::uuid "
            + "and status = 'ACTIVA'", Integer.class, s)).isEqualTo(1);
    }

    @Test
    void cancellingAPublishedServiceTellsEveryoneItIsNoLongerAvailable() {
        Worker w = worker("Cancelación");
        String s = service("19:00", "20:00");
        api.post("/api/v1/services/" + s + "/publish", null, admin);
        api.post("/api/v1/services/" + s + "/cancel", Map.of("reason", "La familia lo anula"), admin);
        assertThat(notice(w.token, "SERVICIO_NO_DISPONIBLE", s).get("body").asString()).contains("se ha cancelado");
        assertThat(offerIds(w)).doesNotContain(s);
    }

    // ------------------------------------------------------------------ utilidades

    record Worker(String id, String name, String email, String token) {
    }

    /** El aviso de ese tipo y servicio entre los últimos de la persona, o null. */
    private JsonNode notice(String token, String kind, String serviceId) {
        for (JsonNode n : api.get("/api/v1/notifications/me?limit=100", token).node()) {
            if (kind.equals(n.get("kind").asString()) && n.has("serviceId")
                && serviceId.equals(n.get("serviceId").asString())) {
                return n;
            }
        }
        return null;
    }

    private List<String> offerIds(Worker w) {
        return StreamSupport.stream(api.get("/api/v1/workers/me/offers", w.token).node().spliterator(), false)
            .map(o -> o.get("serviceId").asString()).toList();
    }

    private String offerId(Worker w, String serviceId) {
        for (JsonNode o : api.get("/api/v1/workers/me/offers", w.token).node()) {
            if (serviceId.equals(o.get("serviceId").asString())) {
                return o.get("assignmentId").asString();
            }
        }
        throw new AssertionError("Sin propuesta para " + w.name);
    }

    private void assign(String serviceId, String workerId) {
        Res r = api.post("/api/v1/services/" + serviceId + "/assign", Map.of("workerId", workerId), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    private String service(String from, String to) {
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

    private static String dni() {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        return n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
    }

    private Worker worker(String name) {
        String email = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = "Prueba " + name + " " + email.substring(2, 6);
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni(), "email", email), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        return new Worker(id, fullName, email, api.login(email, PWD));
    }
}
