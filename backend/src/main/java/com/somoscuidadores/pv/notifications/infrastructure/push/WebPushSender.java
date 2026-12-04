package com.somoscuidadores.pv.notifications.infrastructure.push;

import com.somoscuidadores.pv.notifications.application.port.output.PushSender;
import com.somoscuidadores.pv.notifications.domain.model.PushSubscription;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.interfaces.ECPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Web Push estándar (sin Firebase ni terceros): cifra el aviso para el navegador y lo entrega a su servicio push
 * (Google, Mozilla, Apple, Microsoft) firmado con las claves VAPID del servidor. Sin claves, queda desactivado.
 */
@Component
class WebPushSender implements PushSender {

    static final Duration TTL = Duration.ofHours(24);

    private final String publicKey;
    private final ECPrivateKey privateKey;
    private final String subject;
    private final List<String> allowedHosts;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    WebPushSender(@Value("${app.notifications.push.public-key:}") String publicKey,
                  @Value("${app.notifications.push.private-key:}") String privateKey,
                  @Value("${app.notifications.push.subject:mailto:avisos@somoscuidadores.local}") String subject,
                  @Value("${app.notifications.push.allowed-hosts:}") List<String> allowedHosts,
                  Clock clock) {
        this.subject = subject;
        this.allowedHosts = allowedHosts.stream().map(h -> h.strip().toLowerCase(Locale.ROOT))
            .filter(h -> !h.isEmpty()).toList();
        this.clock = clock;
        if (publicKey.isBlank() || privateKey.isBlank()) {
            this.publicKey = null;
            this.privateKey = null;
            return;
        }
        try {
            var priv = WebPushCrypto.privateKey(Base64.getUrlDecoder().decode(privateKey.strip()));
            var pub = WebPushCrypto.publicKey(Base64.getUrlDecoder().decode(publicKey.strip()));
            if (!WebPushCrypto.matches(priv, pub)) {
                throw new IllegalStateException("Las claves VAPID pública y privada no corresponden entre sí");
            }
            this.publicKey = publicKey.strip();
            this.privateKey = priv;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // Sin incluir el valor de la clave en el mensaje
            throw new IllegalStateException("Claves VAPID no válidas (app.notifications.push.*)", e);
        }
    }

    @Override
    public boolean enabled() {
        return privateKey != null;
    }

    @Override
    public String publicKey() {
        return publicKey;
    }

    @Override
    public boolean accepts(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            boolean local = host.equals("localhost") || host.equals("127.0.0.1");
            boolean secure = "https".equals(uri.getScheme()) || (local && "http".equals(uri.getScheme()));
            return secure && uri.getUserInfo() == null && allowedHosts.stream().anyMatch(h -> matches(host, h));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean matches(String host, String pattern) {
        return pattern.startsWith("*.") ? host.endsWith(pattern.substring(1)) : host.equals(pattern);
    }

    @Override
    public Result send(PushSubscription s, byte[] payload) {
        if (!enabled()) {
            throw new PushFailedException("Push no configurado");
        }
        if (!accepts(s.endpoint())) {
            return Result.GONE; // ya no se admite ese servicio: se borra la suscripción
        }
        URI uri = URI.create(s.endpoint());
        String audience = uri.getScheme() + "://" + uri.getHost() + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
        byte[] body = WebPushCrypto.encrypt(payload, s.publicKey(), s.authSecret());
        HttpRequest request = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/octet-stream")
            .header("Content-Encoding", "aes128gcm")
            .header("TTL", String.valueOf(TTL.toSeconds()))
            .header("Urgency", "normal")
            .header("Authorization", WebPushCrypto.vapidAuthorization(privateKey, publicKey, audience, subject,
                clock.instant().plus(Duration.ofHours(12))))
            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
            .build();
        try {
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) {
                return Result.OK;
            }
            if (status == 404 || status == 410) {
                return Result.GONE;
            }
            throw new PushFailedException("El servicio push respondió " + status);
        } catch (IOException e) {
            throw new PushFailedException("Sin conexión con el servicio push: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PushFailedException("Envío push interrumpido");
        }
    }
}
