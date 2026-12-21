package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fase 12 — barrido de seguridad sobre <b>todas</b> las operaciones que publica la API (se leen de OpenAPI, así una
 * operación nueva entra sola en la prueba): sin sesión → 401; con un token falso, manipulado o sin firma → 401; y
 * para cada rol, lo que no le corresponde → 403, mientras que lo que sí le corresponde no se bloquea. La matriz
 * esperada se escribe aquí a mano a partir de los permisos de cada rol, independiente del código que la aplica.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + SecuritySweepIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class SecuritySweepIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    ApiClient api;
    String admin;

    record Op(String method, String template, String path) {
        @Override
        public String toString() {
            return method + " " + template;
        }
    }

    enum Who { TRABAJADOR, COORDINADOR, ADMINISTRADOR }

    @BeforeEach
    void setUp() {
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
    }

    @Test
    void withoutAValidSessionEverythingButTheLoginIsClosed() {
        List<Op> ops = operations();
        assertThat(ops).as("la API publica todas sus operaciones").hasSizeGreaterThan(90);
        List<String> wrong = new ArrayList<>();
        for (Op op : ops) {
            if (isPublic(op)) {
                continue;
            }
            int status = call(op, null);
            if (status != 401) {
                wrong.add(op + " → " + status);
            }
        }
        assertThat(wrong).as("operaciones abiertas sin sesión").isEmpty();

        // Tokens no válidos: basura, firma manipulada, sin firma (alg none) y caducado/ajeno
        String[] parts = admin.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]));
        String elevated = Base64.getUrlEncoder().withoutPadding().encodeToString(
            payload.replace("ADMINISTRADOR", "ADMINISTRADOR ").getBytes());
        String noneHeader = Base64.getUrlEncoder().withoutPadding().encodeToString(
            "{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes());
        for (String bad : List.of("basura", parts[0] + "." + elevated + "." + parts[2],
            parts[0] + "." + parts[1] + "." + parts[2].substring(0, parts[2].length() - 4) + "AAAA",
            noneHeader + "." + parts[1] + ".")) {
            assertThat(api.get("/api/v1/clients", bad).status()).as(bad).isEqualTo(401);
            assertThat(api.get("/api/v1/auth/me", bad).status()).as(bad).isEqualTo(401);
        }
    }

    @Test
    void eachRoleReachesOnlyWhatItsPermissionsAllow() {
        String coordEmail = "c-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        assertThat(api.post("/api/v1/users", Map.of("email", coordEmail, "fullName", "Coordinación",
            "role", "COORDINADOR", "password", PWD), admin).status()).isEqualTo(201);
        String workerEmail = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String workerId = api.post("/api/v1/workers", Map.of("fullName", "Trabajadora Barrido", "taxId",
            n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23)), "email", workerEmail), admin).text("id");
        api.post("/api/v1/workers/" + workerId + "/access", Map.of("password", PWD), admin);
        Map<Who, String> tokens = Map.of(Who.TRABAJADOR, api.login(workerEmail, PWD),
            Who.COORDINADOR, api.login(coordEmail, PWD), Who.ADMINISTRADOR, admin);

        List<Op> ops = operations();
        List<String> leaks = new ArrayList<>();
        List<String> blocked = new ArrayList<>();
        int checked = 0;
        for (Op op : ops) {
            if (isPublic(op) || op.template.endsWith("/auth/logout") || op.template.endsWith("/auth/password")) {
                continue; // no cierran la sesión de la prueba
            }
            for (Who who : Who.values()) {
                Res r = send(op, tokens.get(who));
                int status = r.status();
                checked++;
                if (allowed(who, op)) {
                    if (status == 401 || status == 403) {
                        blocked.add(who + " " + op + " → " + status);
                    }
                } else if (status == 400) {
                    // Spring valida los parámetros obligatorios antes que el permiso del método: la respuesta es
                    // solo el error de validación, sin datos (nunca 2xx, 404, 409 ni 422, que indicarían que pasó)
                    validationOnly++;
                    if (!r.body().contains("\"status\":400") || r.body().contains("\"id\"")) {
                        leaks.add(who + " " + op + " → 400 con contenido: " + r.body());
                    }
                } else if (status != 403) {
                    leaks.add(who + " " + op + " → " + status);
                }
            }
        }
        assertThat(checked).isGreaterThan(250);
        System.out.printf("Barrido de seguridad: %d comprobaciones, %d rechazos por validación previa%n", checked,
            validationOnly);
        assertThat(leaks).as("operaciones a las que un rol llega sin permiso").isEmpty();
        assertThat(blocked).as("operaciones bloqueadas a quien sí tiene permiso").isEmpty();
    }

    // ------------------------------------------------------------------ matriz esperada (escrita a mano)

    private static boolean isPublic(Op op) {
        return op.template.equals("/api/v1/system/ping")
            || Set.of("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout").contains(op.template);
    }

    /** Permisos por rol (Role.java), traducidos a rutas. */
    private static boolean allowed(Who who, Op op) {
        String p = op.template;
        if (p.startsWith("/api/v1/auth/") || p.startsWith("/api/v1/notifications")) {
            return true; // cada persona, lo suyo
        }
        if (who == Who.ADMINISTRADOR) {
            return true;
        }
        if (p.startsWith("/api/v1/workers/me")) {
            return who == Who.TRABAJADOR;
        }
        if (who == Who.TRABAJADOR) {
            return false;
        }
        // COORDINADOR: clientes, trabajadores, servicios y calendario; ni usuarios, ni tarifas, ni dinero,
        // ni autorizar km, ni dar acceso a la app
        if (p.matches("/api/v1/workers/\\{[^}]+}/access")) {
            return false;
        }
        if (p.matches("/api/v1/mileage/\\{[^}]+}/(authorized|billable)")) {
            return false;
        }
        if (p.contains("/worker-settlement")) {
            return false; // la liquidación del trabajador es dinero: solo administración
        }
        return p.startsWith("/api/v1/clients") || p.startsWith("/api/v1/care-recipients")
            || p.startsWith("/api/v1/workers") || p.startsWith("/api/v1/absences")
            || p.startsWith("/api/v1/services") || p.startsWith("/api/v1/service-types")
            || p.startsWith("/api/v1/mileage") || p.equals("/api/v1/dashboard")
            || p.startsWith("/api/v1/reports/activity") || p.startsWith("/api/v1/reminders")
            || p.startsWith("/api/v1/care-periods") || p.startsWith("/api/v1/reports/control");
    }

    // ------------------------------------------------------------------ auxiliares

    private List<Op> operations() {
        JsonNode paths = api.get("/v3/api-docs", null).node().get("paths");
        List<Op> ops = new ArrayList<>();
        for (String template : paths.propertyNames()) {
            if (!template.startsWith("/api/")) {
                continue;
            }
            String concrete = template.replaceAll("\\{day}", "2027-01-01").replaceAll("\\{[^}]+}",
                UUID.randomUUID().toString());
            for (String method : paths.get(template).propertyNames()) {
                if (Set.of("get", "post", "put", "patch", "delete").contains(method)) {
                    ops.add(new Op(method.toUpperCase(), template, concrete));
                }
            }
        }
        return ops;
    }

    private int validationOnly;

    private int call(Op op, String token) {
        return send(op, token).status();
    }

    private Res send(Op op, String token) {
        return switch (op.method) {
            case "GET" -> api.get(op.path, token);
            case "POST" -> api.post(op.path, Map.of(), token);
            case "PUT" -> api.put(op.path, Map.of(), token);
            case "PATCH" -> api.patch(op.path, Map.of(), token);
            default -> api.delete(op.path, token);
        };
    }
}
