package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Arranca la aplicación COMPLETA (servidor HTTP real + PostgreSQL real) y la ejerce por HTTP,
 * igual que un cliente. Detecta fallos de arranque del contexto (p. ej. beans ambiguos en la
 * configuración de seguridad) que los tests de capa (@WebMvcTest) no ven.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class ApplicationSmokeIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @LocalServerPort
    int port;

    @Autowired
    ApplicationContext context;

    final HttpClient http = HttpClient.newHttpClient();

    @Test
    void noInMemoryUserWithGeneratedPassword() {
        // Spring Boot crea un usuario "user" con contraseña aleatoria si no se excluye su autoconfiguración
        assertThat(context.getBeansOfType(UserDetailsService.class)).isEmpty();
    }

    @Test
    void openApiIsAvailableOutsideProduction() throws Exception {
        assertThat(send(get("/v3/api-docs")).statusCode()).isEqualTo(200);
    }

    @Test
    void pingIsPublic() throws Exception {
        HttpResponse<String> r = send(get("/api/v1/system/ping"));
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.body()).contains("\"timezone\":\"Europe/Madrid\"");
    }

    @Test
    void healthIsUp() throws Exception {
        HttpResponse<String> r = send(get("/actuator/health"));
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(r.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void protectedRouteWithoutTokenIs401() throws Exception {
        assertThat(send(get("/api/v1/workers")).statusCode()).isEqualTo(401);
    }

    @Test
    void corsPreflightAllowsConfiguredOriginOnly() throws Exception {
        HttpResponse<String> ok = send(preflight("http://localhost:5173"));
        assertThat(ok.headers().firstValue("Access-Control-Allow-Origin")).contains("http://localhost:5173");

        HttpResponse<String> denied = send(preflight("https://evil.example"));
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(denied.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    private HttpRequest.Builder get(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
    }

    private HttpRequest.Builder preflight(String origin) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/system/ping"))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", origin)
            .header("Access-Control-Request-Method", "GET");
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
