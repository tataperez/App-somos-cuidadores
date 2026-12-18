package com.somoscuidadores.pv.notifications.infrastructure.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** El adaptador de Brevo, contra un servidor HTTP local que hace de API de Brevo. */
class BrevoEmailSenderTest {

    record Received(Map<String, List<String>> headers, String body) {
    }

    final JsonMapper json = JsonMapper.builder().build();
    final List<Received> received = new CopyOnWriteArrayList<>();
    final AtomicInteger status = new AtomicInteger(201);
    HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/v3/smtp/email", ex -> {
            received.add(new Received(Map.copyOf(ex.getRequestHeaders()),
                new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            byte[] answer = (status.get() == 201 ? "{\"messageId\":\"<1@brevo>\"}" : "{\"code\":\"unauthorized\"}")
                .getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status.get(), answer.length);
            ex.getResponseBody().write(answer);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    BrevoEmailSender sender() {
        return new BrevoEmailSender(json, " clave-de-prueba ",
            "http://localhost:" + server.getAddress().getPort() + "/v3/smtp/email",
            "Somos Cuidadores PV <avisos@pv.test>");
    }

    @Test
    void sendsThePlainTextMessageWithTheVerifiedSenderAndTheApiKey() {
        sender().send("ana@pv.test", "Ya tienes acceso a Somos Cuidadores PV", "Hola, Ana:\n\nTu usuario…");

        assertThat(received).hasSize(1);
        Received r = received.get(0);
        assertThat(r.headers().get("Api-key")).containsExactly("clave-de-prueba");
        JsonNode body = json.readTree(r.body());
        assertThat(body.get("sender").get("name").asString()).isEqualTo("Somos Cuidadores PV");
        assertThat(body.get("sender").get("email").asString()).isEqualTo("avisos@pv.test");
        assertThat(body.get("to").get(0).get("email").asString()).isEqualTo("ana@pv.test");
        assertThat(body.get("subject").asString()).isEqualTo("Ya tienes acceso a Somos Cuidadores PV");
        assertThat(body.get("textContent").asString()).isEqualTo("Hola, Ana:\n\nTu usuario…");
    }

    @Test
    void anHtmlVersionTravelsNextToThePlainText() {
        sender().send("ana@pv.test", "Nuevo servicio disponible - Somos Cuidadores", "Texto",
            "<p><a href=\"https://app/trabajador\">Ver y aceptar el servicio</a></p>");
        JsonNode body = json.readTree(received.get(0).body());
        assertThat(body.get("textContent").asString()).isEqualTo("Texto");
        assertThat(body.get("htmlContent").asString()).contains("Ver y aceptar el servicio");
    }

    @Test
    void aRejectedSendIsAnErrorSoItWillBeRetried() {
        status.set(401);
        assertThatThrownBy(() -> sender().send("ana@pv.test", "Asunto", "Texto"))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("Brevo respondió 401");
    }
}
