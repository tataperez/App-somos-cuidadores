package com.somoscuidadores.pv.notifications.infrastructure.email;

import com.somoscuidadores.pv.notifications.application.port.output.EmailSender;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Correo por la API HTTPS de Brevo (plan gratuito: 300 correos al día). Para servidores que bloquean los puertos
 * SMTP, como el plan gratuito de Render. Se activa con {@code app.notifications.email.provider=brevo} y una clave
 * de API; sin clave no se registra y no se apuntan envíos por correo.
 * <p>
 * El remitente ({@code app.notifications.email.from}) debe estar verificado en Brevo («Senders»).
 */
@Component
@ConditionalOnExpression("'${app.notifications.email.provider:none}' == 'brevo' and '${app.notifications.email.brevo.api-key:}' != ''")
class BrevoEmailSender implements EmailSender {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final JsonMapper json;
    private final URI endpoint;
    private final String apiKey;
    private final InternetAddress from;

    BrevoEmailSender(JsonMapper json,
                     @Value("${app.notifications.email.brevo.api-key}") String apiKey,
                     @Value("${app.notifications.email.brevo.url:https://api.brevo.com/v3/smtp/email}") String endpoint,
                     @Value("${app.notifications.email.from:Somos Cuidadores PV <avisos@somoscuidadores.local>}") String from) {
        this.json = json;
        this.apiKey = apiKey.strip();
        this.endpoint = URI.create(endpoint);
        try {
            this.from = new InternetAddress(from, true);
        } catch (AddressException e) {
            throw new IllegalStateException("Remitente de correo no válido (MAIL_FROM): " + e.getMessage(), e);
        }
    }

    @Override
    public void send(String to, String subject, String text) {
        send(to, subject, text, null);
    }

    @Override
    public void send(String to, String subject, String text, String html) {
        String name = from.getPersonal() != null ? from.getPersonal() : "Somos Cuidadores PV";
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("sender", Map.of("name", name, "email", from.getAddress()));
        payload.put("to", List.of(Map.of("email", to)));
        payload.put("subject", subject);
        payload.put("textContent", text);
        if (html != null) {
            payload.put("htmlContent", html);
        }
        String body = json.writeValueAsString(payload);
        HttpRequest request = HttpRequest.newBuilder(endpoint)
            .timeout(TIMEOUT)
            .header("api-key", apiKey)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo conectar con Brevo ("
                + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Envío a Brevo interrumpido", e);
        }
        // Un fallo se señala con una excepción: DeliveryService lo reintentará
        if (response.statusCode() / 100 != 2) {
            String detail = response.body() == null ? "" : response.body();
            throw new IllegalStateException("Brevo respondió " + response.statusCode() + ": "
                + detail.substring(0, Math.min(detail.length(), 300)));
        }
    }
}
