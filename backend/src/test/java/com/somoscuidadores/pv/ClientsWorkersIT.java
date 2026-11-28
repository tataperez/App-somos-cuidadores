package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * Fase 4 de extremo a extremo (HTTP real + PostgreSQL 17): clientes y personas atendidas, trabajadores,
 * habilitaciones, disponibilidad, ausencias, acceso del trabajador y permisos por rol.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + ClientsWorkersIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class ClientsWorkersIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Madrid"));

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

    @BeforeEach
    void setUp() {
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
    }

    // ================================================================== clientes

    @Test
    void clientWithCareRecipientsPersistsAndSearchIgnoresAccents() {
        String nif = uniqueDni();
        Res created = api.post("/api/v1/clients", Map.of("fullName", "María José Núñez", "taxId", nif.toLowerCase(),
            "phone", "600 11 22 33", "email", "MJ@Example.com"), admin);
        assertThat(created.status()).isEqualTo(201);
        String id = created.text("id");
        assertThat(created.text("taxId")).isEqualTo(nif);
        assertThat(created.text("phone")).isEqualTo("600112233");

        Res withRecipient = api.post("/api/v1/clients/" + id + "/recipients", Map.of("fullName", "Carmen Núñez",
            "birthDate", "1938-05-02", "address", "Calle Mayor 1, 2ºB", "postalCode", "28013", "city", "Madrid",
            "careNotes", "Diabetes tipo 2; movilidad reducida"), admin);
        assertThat(withRecipient.status()).isEqualTo(201);
        JsonNode recipient = withRecipient.node().get("recipients").get(0);
        assertThat(recipient.get("careNotes").asString()).contains("Diabetes");

        // Persistencia real: otra sesión, búsqueda sin acentos por el nombre de la persona atendida
        String again = api.login("jefa@pv.test", ADMIN_PASSWORD);
        JsonNode page = api.get("/api/v1/clients?q=carmen%20nunez", again).node();
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        assertThat(page.get("content").get(0).get("activeRecipients").asInt()).isEqualTo(1);
        assertThat(api.get("/api/v1/clients?q=" + nif.substring(0, 6), again).node().get("totalElements").asLong())
            .isEqualTo(1);

        // Las notas de salud nunca se copian a la auditoría
        Integer leaked = jdbc.queryForObject(
            "select count(*) from audit_log where changes::text ilike '%diabetes%'", Integer.class);
        assertThat(leaked).isZero();
        assertThat(jdbc.queryForObject(
            "select changes->>'notasCuidado' from audit_log where action = 'PERSONA_ATENDIDA_CREADA' and entity_id = ?",
            String.class, recipient.get("id").asString())).isEqualTo("modificado");
    }

    @Test
    void clientValidationDuplicatesAndOptimisticLocking() {
        Res bad = api.post("/api/v1/clients", Map.of("fullName", "X", "taxId", "12345678A"), admin);
        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.body()).contains("urn:pv:problem:nif-invalido");
        assertThat(api.post("/api/v1/clients", Map.of("fullName", " "), admin).body())
            .contains("urn:pv:problem:campo-obligatorio");

        String nif = uniqueDni();
        String id = api.post("/api/v1/clients", Map.of("fullName", "Uno", "taxId", nif), admin).text("id");
        assertThat(api.post("/api/v1/clients", Map.of("fullName", "Dos", "taxId", nif), admin).body())
            .contains("urn:pv:problem:nif-duplicado");

        Map<String, Object> edit = new HashMap<>(Map.of("fullName", "Uno editado", "taxId", nif, "version", 0));
        assertThat(api.put("/api/v1/clients/" + id, edit, admin).node().get("version").asLong()).isEqualTo(1);
        // Segunda edición con la versión antigua (otra pestaña): conflicto, no se pisa el cambio
        edit.put("fullName", "Cambio perdido");
        Res stale = api.put("/api/v1/clients/" + id, edit, admin);
        assertThat(stale.status()).isEqualTo(409);
        assertThat(stale.body()).contains("urn:pv:problem:modificacion-concurrente");
        assertThat(api.get("/api/v1/clients/" + id, admin).text("fullName")).isEqualTo("Uno editado");

        Res deactivated = api.patch("/api/v1/clients/" + id + "/status", Map.of("status", "INACTIVO"), admin);
        assertThat(deactivated.text("status")).isEqualTo("INACTIVO");
        assertThat(api.get("/api/v1/clients?status=ACTIVO&q=" + nif, admin).node().get("totalElements").asLong())
            .isZero();
    }

    // ================================================================== trabajadores

    @Test
    void workerProfileQualificationsAndAvailability() {
        String id = createWorker("Lucía Ortega", null).text("id");

        Res q = api.post("/api/v1/workers/" + id + "/qualifications", Map.of("type", "PRIMEROS_AUXILIOS",
            "issuedOn", TODAY.minusYears(2).toString(), "expiresOn", TODAY.minusDays(1).toString()), admin);
        assertThat(q.status()).isEqualTo(201);
        assertThat(q.node().get("qualifications").get(0).get("expired").asBoolean()).isTrue();
        assertThat(api.get("/api/v1/workers?q=lucia", admin).node().get("content").get(0)
            .get("expiredQualifications").asInt()).isEqualTo(1);

        Res week = api.put("/api/v1/workers/" + id + "/availability", List.of(
            Map.of("dayOfWeek", 3, "start", "15:00", "end", "19:00"),
            Map.of("dayOfWeek", 1, "start", "09:00", "end", "14:00")), admin);
        assertThat(week.status()).isEqualTo(200);
        assertThat(week.node().get("availability").get(0).get("dayOfWeek").asInt()).isEqualTo(1);

        Res overlap = api.put("/api/v1/workers/" + id + "/availability", List.of(
            Map.of("dayOfWeek", 1, "start", "09:00", "end", "14:00"),
            Map.of("dayOfWeek", 1, "start", "13:00", "end", "16:00")), admin);
        assertThat(overlap.status()).isEqualTo(400);
        assertThat(overlap.body()).contains("urn:pv:problem:disponibilidad-invalida");
        assertThat(api.get("/api/v1/workers/" + id, admin).node().get("availability").size()).isEqualTo(2);

        assertThat(api.post("/api/v1/workers", Map.of("fullName", "Empresa", "taxId", "B12345674"), admin).body())
            .contains("urn:pv:problem:nif-invalido");
    }

    @Test
    void absencesRequestApproveAndPreventOverlaps() {
        String email = unique("aus");
        String workerId = createWorker("Pedro Gil", email).text("id");
        api.post("/api/v1/workers/" + workerId + "/access", Map.of("password", PWD), admin);
        String worker = api.login(email, PWD);

        Map<String, Object> vacation = Map.of("type", "VACACIONES", "startDate", TODAY.plusDays(10).toString(),
            "endDate", TODAY.plusDays(14).toString(), "reason", "Viaje familiar");
        Res requested = api.post("/api/v1/workers/me/absences", vacation, worker);
        assertThat(requested.status()).isEqualTo(201);
        String absenceId = requested.node().get("absences").get(0).get("id").asString();

        // Coincide con la solicitada: no se permite una segunda (ni por el trabajador ni por la oficina)
        Res overlap = api.post("/api/v1/workers/me/absences", Map.of("type", "ASUNTOS_PROPIOS",
            "startDate", TODAY.plusDays(12).toString(), "endDate", TODAY.plusDays(12).toString()), worker);
        assertThat(overlap.status()).isEqualTo(409);
        assertThat(overlap.body()).contains("urn:pv:problem:ausencia-solapada");
        assertThat(api.post("/api/v1/workers/" + workerId + "/absences", vacation, admin).status()).isEqualTo(409);

        JsonNode pending = api.get("/api/v1/absences/pending", admin).node();
        assertThat(pending.toString()).contains(absenceId, "Pedro Gil");

        Res approved = api.post("/api/v1/absences/" + absenceId + "/approve", null, admin);
        assertThat(approved.text("status")).isEqualTo("APROBADA");
        assertThat(api.post("/api/v1/absences/" + absenceId + "/reject", null, admin).status()).isEqualTo(422);

        // El trabajador puede retirarla (aún no ha empezado) y entonces las fechas quedan libres
        Res cancelled = api.post("/api/v1/workers/me/absences/" + absenceId + "/cancel", null, worker);
        assertThat(cancelled.node().get("absences").get(0).get("status").asString()).isEqualTo("CANCELADA");
        assertThat(api.post("/api/v1/workers/me/absences", vacation, worker).status()).isEqualTo(201);

        // Solicitar en el pasado no está permitido al trabajador
        assertThat(api.post("/api/v1/workers/me/absences", Map.of("type", "OTRA",
            "startDate", TODAY.minusDays(2).toString(), "endDate", TODAY.toString()), worker).status()).isEqualTo(400);
    }

    @Test
    void workerAccessSelfServiceAndIsolation() {
        String emailA = unique("a");
        String a = createWorker("Ana Ruiz", emailA, "Notas internas de la oficina").text("id");
        String b = createWorker("Berta Sanz", unique("b")).text("id");
        api.post("/api/v1/workers/" + b + "/absences", Map.of("type", "BAJA_MEDICA",
            "startDate", TODAY.toString(), "endDate", TODAY.plusDays(3).toString()), admin);
        String absenceOfB = api.get("/api/v1/workers/" + b, admin).node().get("absences").get(0).get("id").asString();

        assertThat(api.post("/api/v1/workers/" + a + "/access", Map.of("password", PWD), admin).node()
            .get("hasAccess").asBoolean()).isTrue();
        assertThat(api.post("/api/v1/workers/" + a + "/access", Map.of("password", PWD), admin).status())
            .isEqualTo(409);
        String worker = api.login(emailA, PWD);

        JsonNode me = api.get("/api/v1/workers/me", worker).node();
        assertThat(me.get("id").asString()).isEqualTo(a);
        assertThat(me.has("notes")).isFalse(); // las notas internas no se muestran al trabajador

        // No puede ver ni tocar datos de otros trabajadores ni de clientes
        assertThat(api.get("/api/v1/workers/" + b, worker).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/workers", worker).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/clients", worker).status()).isEqualTo(403);
        assertThat(api.post("/api/v1/workers/me/absences/" + absenceOfB + "/cancel", null, worker).status())
            .isEqualTo(404);

        // Dar de baja al trabajador corta también su acceso
        assertThat(api.patch("/api/v1/workers/" + a + "/status", Map.of("status", "INACTIVO"), admin).status())
            .isEqualTo(200);
        assertThat(api.post("/api/v1/auth/login", Map.of("email", emailA, "password", PWD), null).status())
            .isEqualTo(401);
    }

    @Test
    void coordinatorManagesClientsAndWorkersButCannotGrantAccess() {
        String coordEmail = unique("coord");
        api.post("/api/v1/users", Map.of("email", coordEmail, "fullName", "Coordinación", "role", "COORDINADOR",
            "password", PWD), admin);
        String coord = api.login(coordEmail, PWD);

        assertThat(api.post("/api/v1/clients", Map.of("fullName", "Cliente de coordinación"), coord).status())
            .isEqualTo(201);
        String workerId = api.post("/api/v1/workers", Map.of("fullName", "Trabajador de coordinación",
            "taxId", uniqueDni(), "email", unique("tc")), coord).text("id");
        assertThat(api.post("/api/v1/workers/" + workerId + "/access", Map.of("password", PWD), coord).status())
            .isEqualTo(403);
        assertThat(api.get("/api/v1/absences/pending", coord).status()).isEqualTo(200);

        assertThat(jdbc.queryForObject(
            "select count(*) from audit_log where actor_label = ? and action in ('CLIENTE_CREADO','TRABAJADOR_CREADO')",
            Integer.class, coordEmail)).isEqualTo(2);
    }

    // ================================================================== utilidades

    private Res createWorker(String name, String email) {
        return createWorker(name, email, null);
    }

    private Res createWorker(String name, String email, String notes) {
        Map<String, Object> body = new HashMap<>(Map.of("fullName", name, "taxId", uniqueDni()));
        if (email != null) body.put("email", email);
        if (notes != null) body.put("notes", notes);
        Res r = api.post("/api/v1/workers", body, admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return r;
    }

    private static String uniqueDni() {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        return n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
    }
}
