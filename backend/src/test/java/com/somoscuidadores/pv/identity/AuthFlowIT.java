package com.somoscuidadores.pv.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
 * Flujo completo de autenticación y autorización contra la aplicación real (HTTP + PostgreSQL),
 * como lo vería el navegador: cookies, códigos de estado, Problem Details y auditoría persistida.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=admin@pv.test",
    "app.bootstrap.admin.password=" + AuthFlowIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class AuthFlowIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    final HttpClient http = HttpClient.newHttpClient();

    // ------------------------------------------------------------------ escenarios

    @Test
    void adminBootstrapLoginSetsSecureCookieAndMeReturnsPermissions() throws Exception {
        HttpResponse<String> login = login("admin@pv.test", ADMIN_PASSWORD);

        assertThat(login.statusCode()).isEqualTo(200);
        String setCookie = login.headers().firstValue("Set-Cookie").orElseThrow();
        assertThat(setCookie).startsWith("pv_refresh=").contains("HttpOnly", "SameSite=Strict", "Path=/api/v1/auth");
        assertThat(login.headers().firstValue("Cache-Control")).contains("no-store");
        JsonNode body = json.readTree(login.body());
        assertThat(body.has("refreshToken")).isFalse(); // nunca en el cuerpo: solo en la cookie HttpOnly
        assertThat(body.get("tokenType").asString()).isEqualTo("Bearer");

        JsonNode me = json.readTree(send(get("/api/v1/auth/me", token(login))).body());
        assertThat(me.get("role").asString()).isEqualTo("ADMINISTRADOR");
        assertThat(me.get("permissions").toString()).contains("USUARIOS_GESTIONAR");

        HttpResponse<String> anonymous = send(get("/api/v1/auth/me", null));
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(anonymous.body()).contains("urn:pv:problem:no-autenticado");
    }

    @Test
    void onlyAdministratorsManageUsers() throws Exception {
        String admin = token(login("admin@pv.test", ADMIN_PASSWORD));
        String coordEmail = unique("coord");
        String workerEmail = unique("trab");
        assertThat(createUser(admin, coordEmail, "COORDINADOR").statusCode()).isEqualTo(201);
        assertThat(createUser(admin, workerEmail, "TRABAJADOR").statusCode()).isEqualTo(201);

        String coordinator = token(login(coordEmail, PWD));
        String worker = token(login(workerEmail, PWD));

        assertThat(send(get("/api/v1/users", admin)).statusCode()).isEqualTo(200);
        HttpResponse<String> denied = send(get("/api/v1/users", coordinator));
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(denied.body()).contains("urn:pv:problem:sin-permiso");
        assertThat(send(get("/api/v1/users", worker)).statusCode()).isEqualTo(403);
        assertThat(createUser(worker, unique("x"), "ADMINISTRADOR").statusCode()).isEqualTo(403);

        // Un token manipulado (rol cambiado sin firma válida) se rechaza
        String[] parts = worker.split("\\.");
        String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            new String(java.util.Base64.getUrlDecoder().decode(parts[1]))
                .replace("TRABAJADOR", "ADMINISTRADOR").getBytes());
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];
        assertThat(send(get("/api/v1/users", forged)).statusCode()).isEqualTo(401);
    }

    @Test
    void refreshRotatesCookieAndLogoutInvalidatesIt() throws Exception {
        String email = createWorker();
        HttpResponse<String> login = login(email, PWD);
        String cookieA = cookie(login);

        HttpResponse<String> refreshed = refresh(cookieA);
        assertThat(refreshed.statusCode()).isEqualTo(200);
        String cookieB = cookie(refreshed);
        assertThat(cookieB).isNotEqualTo(cookieA);
        assertThat(send(get("/api/v1/auth/me", token(refreshed))).statusCode()).isEqualTo(200);

        // Reutilizar A justo después (otra pestaña) se rechaza, pero no mata la sesión vigente
        assertThat(refresh(cookieA).statusCode()).isEqualTo(401);
        HttpResponse<String> again = refresh(cookieB);
        assertThat(again.statusCode()).isEqualTo(200);
        String cookieC = cookie(again);

        HttpResponse<String> logout = send(post("/api/v1/auth/logout", null, null).header("Cookie", cookieC));
        assertThat(logout.statusCode()).isEqualTo(204);
        assertThat(logout.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");

        HttpResponse<String> afterLogout = refresh(cookieC);
        assertThat(afterLogout.statusCode()).isEqualTo(401);
        assertThat(afterLogout.body()).contains("urn:pv:problem:sesion-invalida");
        assertThat(refresh(null).statusCode()).isEqualTo(401);
    }

    @Test
    void repeatedFailuresLockTheAccountAndAreAudited() throws Exception {
        String email = createWorker();
        for (int i = 0; i < 5; i++) {
            HttpResponse<String> bad = login(email, "contraseña equivocada");
            assertThat(bad.statusCode()).isEqualTo(401);
            assertThat(bad.body()).contains("urn:pv:problem:credenciales-invalidas");
        }
        assertThat(login(email, PWD).statusCode()).isEqualTo(401); // bloqueada aunque la contraseña sea buena
        HttpResponse<String> unknown = login(unique("nadie"), PWD);
        assertThat(unknown.statusCode()).isEqualTo(401);
        assertThat(unknown.body()).isEqualTo(login(email, "otra").body()); // misma respuesta: no revela si existe

        List<String> actions = jdbc.queryForList(
            "select action from audit_log where actor_label = ? order by occurred_at, id", String.class, email);
        assertThat(actions).startsWith("LOGIN_FALLIDO", "LOGIN_FALLIDO", "LOGIN_FALLIDO", "LOGIN_FALLIDO",
            "LOGIN_FALLIDO", "LOGIN_RECHAZADO");
        Integer passwordsInAudit = jdbc.queryForObject(
            "select count(*) from audit_log where changes::text ilike '%contraseña%'", Integer.class);
        assertThat(passwordsInAudit).isZero();
    }

    @Test
    void validationDuplicatesAndWeakPasswordsReturnProblemDetails() throws Exception {
        String admin = token(login("admin@pv.test", ADMIN_PASSWORD));

        HttpResponse<String> empty = send(post("/api/v1/auth/login", "{}", null));
        assertThat(empty.statusCode()).isEqualTo(400);
        assertThat(empty.headers().firstValue("Content-Type")).hasValueSatisfying(
            ct -> assertThat(ct).contains("application/problem+json"));
        assertThat(json.readTree(empty.body()).get("errors").size()).isEqualTo(2);

        String email = unique("dup");
        assertThat(createUser(admin, email, "TRABAJADOR").statusCode()).isEqualTo(201);
        HttpResponse<String> dup = createUser(admin, email.toUpperCase(), "TRABAJADOR");
        assertThat(dup.statusCode()).isEqualTo(409);
        assertThat(dup.body()).contains("urn:pv:problem:email-duplicado");

        HttpResponse<String> weak = send(post("/api/v1/users", json.writeValueAsString(Map.of(
            "email", unique("weak"), "fullName", "Débil", "role", "TRABAJADOR", "password", "1234")), admin));
        assertThat(weak.statusCode()).isEqualTo(400);
        assertThat(weak.body()).contains("urn:pv:problem:contrasena-debil");
    }

    @Test
    void disablingAUserEndsTheirSessionAndBlocksLogin() throws Exception {
        String admin = token(login("admin@pv.test", ADMIN_PASSWORD));
        String email = createWorker();
        String workerCookie = cookie(login(email, PWD));
        UUID id = userIdByEmail(admin, email);

        HttpResponse<String> patch = send(patch("/api/v1/users/" + id, "{\"status\":\"DESACTIVADO\"}", admin));
        assertThat(patch.statusCode()).isEqualTo(200);

        assertThat(refresh(workerCookie).statusCode()).isEqualTo(401);
        assertThat(login(email, PWD).statusCode()).isEqualTo(401);
    }

    @Test
    void administratorCannotDemoteThemselves() throws Exception {
        HttpResponse<String> login = login("admin@pv.test", ADMIN_PASSWORD);
        UUID self = UUID.fromString(json.readTree(login.body()).get("user").get("id").asString());

        HttpResponse<String> r = send(patch("/api/v1/users/" + self, "{\"role\":\"TRABAJADOR\"}", token(login)));
        assertThat(r.statusCode()).isEqualTo(422);
        assertThat(r.body()).contains("urn:pv:problem:auto-modificacion");
    }

    @Test
    void changingOwnPasswordClosesSessionsAndNewPasswordWorks() throws Exception {
        String email = createWorker();
        HttpResponse<String> login = login(email, PWD);
        String body = json.writeValueAsString(Map.of("currentPassword", PWD, "newPassword", "otra frase larga 99"));

        HttpResponse<String> changed = send(post("/api/v1/auth/password", body, token(login)));
        assertThat(changed.statusCode()).isEqualTo(204);

        assertThat(refresh(cookie(login)).statusCode()).isEqualTo(401);
        assertThat(login(email, PWD).statusCode()).isEqualTo(401);
        assertThat(login(email, "otra frase larga 99").statusCode()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ utilidades

    private String createWorker() throws Exception {
        String admin = token(login("admin@pv.test", ADMIN_PASSWORD));
        String email = unique("trab");
        assertThat(createUser(admin, email, "TRABAJADOR").statusCode()).isEqualTo(201);
        return email;
    }

    private UUID userIdByEmail(String adminToken, String email) throws Exception {
        for (JsonNode u : json.readTree(send(get("/api/v1/users", adminToken)).body())) {
            if (u.get("email").asString().equals(email)) {
                return UUID.fromString(u.get("id").asString());
            }
        }
        throw new AssertionError("no encontrado: " + email);
    }

    private HttpResponse<String> createUser(String bearer, String email, String role) throws Exception {
        return send(post("/api/v1/users", json.writeValueAsString(Map.of(
            "email", email, "fullName", "Persona " + role, "role", role, "password", PWD)), bearer));
    }

    private HttpResponse<String> login(String email, String password) throws Exception {
        return send(post("/api/v1/auth/login",
            json.writeValueAsString(Map.of("email", email, "password", password)), null));
    }

    private HttpResponse<String> refresh(String cookie) throws Exception {
        HttpRequest.Builder b = post("/api/v1/auth/refresh", null, null);
        if (cookie != null) {
            b.header("Cookie", cookie);
        }
        return send(b);
    }

    private String token(HttpResponse<String> loginResponse) throws Exception {
        assertThat(loginResponse.statusCode()).as(loginResponse.body()).isEqualTo(200);
        return json.readTree(loginResponse.body()).get("accessToken").asString();
    }

    /** Devuelve "pv_refresh=valor" listo para enviarlo en la cabecera Cookie. */
    private static String cookie(HttpResponse<String> r) {
        Optional<String> sc = r.headers().allValues("Set-Cookie").stream()
            .filter(c -> c.startsWith("pv_refresh=")).findFirst();
        return sc.orElseThrow().split(";", 2)[0];
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
    }

    private HttpRequest.Builder get(String path, String bearer) {
        return withAuth(HttpRequest.newBuilder(uri(path)).GET(), bearer);
    }

    private HttpRequest.Builder post(String path, String jsonBody, String bearer) {
        return withAuth(HttpRequest.newBuilder(uri(path))
            .header("Content-Type", "application/json")
            .POST(jsonBody == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(jsonBody)),
            bearer);
    }

    private HttpRequest.Builder patch(String path, String jsonBody, String bearer) {
        return withAuth(HttpRequest.newBuilder(uri(path))
            .header("Content-Type", "application/json")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody)), bearer);
    }

    private static HttpRequest.Builder withAuth(HttpRequest.Builder b, String bearer) {
        return bearer == null ? b : b.header("Authorization", "Bearer " + bearer);
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder b) throws Exception {
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}
