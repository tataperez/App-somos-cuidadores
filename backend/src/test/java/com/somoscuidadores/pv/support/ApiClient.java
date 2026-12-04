package com.somoscuidadores.pv.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Cliente HTTP mínimo para pruebas de integración contra el servidor real (puerto aleatorio). */
public final class ApiClient {

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json;
    private final int port;

    public ApiClient(int port, JsonMapper json) {
        this.port = port;
        this.json = json;
    }

    /** Respuesta con acceso cómodo al JSON. */
    public record Res(int status, String body, JsonMapper json) {

        public JsonNode node() {
            return json.readTree(body);
        }

        public String text(String field) {
            return node().get(field).asString();
        }
    }

    public String login(String email, String password) {
        Res r = post("/api/v1/auth/login", Map.of("email", email, "password", password), null);
        if (r.status() != 200) {
            throw new AssertionError("login " + email + " -> " + r.status() + " " + r.body());
        }
        return r.text("accessToken");
    }

    public Res get(String path, String token) {
        return send(base(path, token).GET());
    }

    public Res post(String path, Object body, String token) {
        return send(base(path, token).POST(publisher(body)));
    }

    public Res put(String path, Object body, String token) {
        return send(base(path, token).PUT(publisher(body)));
    }

    public Res patch(String path, Object body, String token) {
        return send(base(path, token).method("PATCH", publisher(body)));
    }

    public Res delete(String path, String token) {
        return send(base(path, token).DELETE());
    }

    public Res delete(String path, Object body, String token) {
        return send(base(path, token).method("DELETE", publisher(body)));
    }

    private HttpRequest.BodyPublisher publisher(Object body) {
        return body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body));
    }

    private HttpRequest.Builder base(String path, String token) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/json");
        return token == null ? b : b.header("Authorization", "Bearer " + token);
    }

    private Res send(HttpRequest.Builder b) {
        try {
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new Res(r.statusCode(), r.body(), json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
