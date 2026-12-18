package com.somoscuidadores.pv.notifications.application.usecase;

import com.somoscuidadores.pv.notifications.application.port.output.ContactEmailRepository;
import com.somoscuidadores.pv.notifications.application.port.output.ContactEmailRepository.ClaimedEmail;
import com.somoscuidadores.pv.identity.application.port.input.UserDirectoryUseCase;
import com.somoscuidadores.pv.identity.application.port.input.UserDirectoryUseCase.UserContact;
import com.somoscuidadores.pv.notifications.application.port.input.DeliverNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.output.DeliveryRepository;
import com.somoscuidadores.pv.notifications.application.port.output.DeliveryRepository.Claimed;
import com.somoscuidadores.pv.notifications.application.port.output.EmailSender;
import com.somoscuidadores.pv.notifications.application.port.output.PreferenceRepository;
import com.somoscuidadores.pv.notifications.application.port.output.PushSender;
import com.somoscuidadores.pv.notifications.application.port.output.PushSender.PushFailedException;
import com.somoscuidadores.pv.notifications.application.port.output.PushSubscriptionRepository;
import com.somoscuidadores.pv.notifications.domain.model.Delivery;
import com.somoscuidadores.pv.notifications.domain.model.Notification;
import com.somoscuidadores.pv.notifications.domain.model.NotificationPreferences;
import com.somoscuidadores.pv.notifications.domain.model.PushSubscription;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Entrega los envíos pendientes. Cada lote se reserva en una transacción corta (SKIP LOCKED, así varias
 * instancias no envían lo mismo) y se envía fuera de ella; un fallo se reintenta con espera creciente.
 */
@Service
public class DeliveryService implements DeliverNotificationsUseCase {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);
    static final int BATCH = 50;
    /** Tiempo que un lote queda reservado: si la instancia cae, otra lo recoge pasado este plazo. */
    static final Duration LEASE = Duration.ofMinutes(5);

    private final DeliveryRepository deliveries;
    private final ContactEmailRepository contactEmails;
    private final PreferenceRepository preferences;
    private final PushSubscriptionRepository subscriptions;
    private final ObjectProvider<EmailSender> email;
    private final PushSender push;
    private final UserDirectoryUseCase users;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final Clock clock;
    private final String publicUrl;

    public DeliveryService(DeliveryRepository deliveries, ContactEmailRepository contactEmails,
                           PreferenceRepository preferences,
                           PushSubscriptionRepository subscriptions, ObjectProvider<EmailSender> email,
                           PushSender push, UserDirectoryUseCase users, TransactionTemplate tx, JsonMapper json,
                           Clock clock, @Value("${app.public-url:http://localhost:5173}") String publicUrl) {
        this.deliveries = deliveries;
        this.contactEmails = contactEmails;
        this.preferences = preferences;
        this.subscriptions = subscriptions;
        this.email = email;
        this.push = push;
        this.users = users;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    @Override
    public int deliverDue() {
        Instant now = clock.instant();
        List<Claimed> batch = tx.execute(s -> deliveries.claimDue(now, now.plus(LEASE), BATCH));
        int done = 0;
        if (batch != null) {
            for (Claimed d : batch) {
                try {
                    deliver(d);
                } catch (RuntimeException e) {
                    failed(d, e);
                }
            }
            done = batch.size();
        }
        return done + deliverContactEmails(now);
    }

    /** Correos a personas sin cuenta (clientes): mismo lote, reserva y reintentos que los avisos. */
    private int deliverContactEmails(Instant now) {
        List<ClaimedEmail> batch = tx.execute(s -> contactEmails.claimDue(now, now.plus(LEASE), BATCH));
        if (batch == null || batch.isEmpty()) {
            return 0;
        }
        EmailSender sender = email.getIfAvailable();
        for (ClaimedEmail e : batch) {
            try {
                if (sender == null) {
                    contactEmails.fail(e.id(), "Correo desactivado");
                    continue;
                }
                sender.send(e.to(), e.subject(), contactText(e));
                contactEmails.markSent(e.id(), clock.instant());
            } catch (RuntimeException ex) {
                String error = truncate(ex.getClass().getSimpleName() + ": " + ex.getMessage());
                Optional<Duration> wait = Delivery.retryDelay(e.attempts());
                if (wait.isPresent()) {
                    log.warn("Correo a contacto {} fallido (intento {}): {}", e.id(), e.attempts(), error);
                    contactEmails.retry(e.id(), clock.instant().plus(wait.get()), error);
                } else {
                    log.error("Correo a contacto {} FALLIDO tras {} intentos: {}", e.id(), e.attempts(), error);
                    contactEmails.fail(e.id(), error);
                }
            }
        }
        return batch.size();
    }

    String contactText(ClaimedEmail e) {
        return "Hola, " + e.name() + ":\n\n" + e.body() + "\n\n"
            + "—\nSomos Cuidadores PV. Recibe este correo porque pidió que le avisáramos al finalizar cada servicio. "
            + "Si prefiere no recibirlo, díganoslo y lo desactivaremos.\n";
    }

    private void deliver(Claimed d) {
        Notification n = d.notification();
        Optional<UserContact> contact = users.contact(n.recipientUserId());
        if (contact.isEmpty() || !contact.get().active()) {
            deliveries.cancel(d.id(), "Cuenta inactiva");
            return;
        }
        NotificationPreferences p = preferences.find(n.recipientUserId())
            .orElseGet(() -> NotificationPreferences.defaults(n.recipientUserId()));
        switch (d.channel()) {
            case CORREO -> email(d, n, contact.get(), p);
            case PUSH -> push(d, n, p);
        }
    }

    private void email(Claimed d, Notification n, UserContact contact, NotificationPreferences p) {
        EmailSender sender = email.getIfAvailable();
        if (sender == null || (!p.emailEnabled() && d.privateNote() == null)) {
            deliveries.cancel(d.id(), "Correo desactivado");
            return;
        }
        // Un texto privado (p. ej. la contraseña) va solo al correo de la cuenta, nunca al alternativo
        String to = p.email() != null && d.privateNote() == null ? p.email() : contact.email();
        sender.send(to, n.title(), emailText(n, contact.fullName(), d.privateNote()),
            emailHtml(n, contact.fullName(), d.privateNote()));
        deliveries.markSent(d.id(), clock.instant());
    }

    String emailText(Notification n, String name) {
        return emailText(n, name, null);
    }

    String emailText(Notification n, String name, String privateNote) {
        StringBuilder text = new StringBuilder()
            .append("Hola, ").append(name).append(":\n\n")
            .append(n.body()).append("\n\n");
        if (privateNote != null) {
            text.append(privateNote).append("\n\n");
        }
        if (n.link() != null) {
            text.append("Ábrelo en la aplicación: ").append(publicUrl).append(n.link()).append("\n\n");
        }
        return text.append("—\nSomos Cuidadores PV. Recibes este correo porque tienes activados los avisos por ")
            .append("correo; puedes desactivarlos en «Mi cuenta».\n").toString();
    }

    /** Versión HTML del correo: mismo contenido, con un botón para abrir la app (o aceptar el servicio). */
    String emailHtml(Notification n, String name, String privateNote) {
        StringBuilder h = new StringBuilder()
            .append("<!DOCTYPE html><html lang=\"es\"><body style=\"margin:0;padding:24px;background:#f6f4f0;")
            .append("font-family:Arial,Helvetica,sans-serif;color:#1f1d1b\">")
            .append("<div style=\"max-width:560px;margin:0 auto;background:#ffffff;border-radius:16px;padding:28px;")
            .append("border-top:4px solid #c81e1e\">")
            .append("<p style=\"margin:0 0 4px;font-size:13px;letter-spacing:2px;color:#c81e1e;font-weight:bold\">")
            .append("SOMOS CUIDADORES</p>")
            .append("<h1 style=\"margin:0 0 16px;font-size:20px\">").append(esc(n.title())).append("</h1>")
            .append("<p style=\"margin:0 0 12px\">Hola, ").append(esc(name)).append(":</p>")
            .append(paragraphs(n.body()));
        if (privateNote != null) {
            h.append("<div style=\"margin:16px 0;padding:12px 16px;background:#fdecec;border-radius:12px\">")
                .append(paragraphs(privateNote)).append("</div>");
        }
        if (n.link() != null) {
            String label = switch (n.kind()) {
                case SERVICIO_DISPONIBLE -> "Ver y aceptar el servicio";
                case BIENVENIDA -> "Elegir mi contraseña";
                default -> "Abrir en la aplicación";
            };
            h.append("<p style=\"margin:24px 0\"><a href=\"").append(esc(publicUrl + n.link()))
                .append("\" style=\"display:inline-block;background:#c81e1e;color:#ffffff;text-decoration:none;")
                .append("font-weight:bold;padding:14px 22px;border-radius:12px\">").append(label).append("</a></p>");
        }
        return h.append("<p style=\"margin:24px 0 0;font-size:12px;color:#6b6560\">Somos Cuidadores PV. Recibes este ")
            .append("correo porque tienes activados los avisos por correo; puedes desactivarlos en «Mi cuenta».</p>")
            .append("</div></body></html>").toString();
    }

    private static String paragraphs(String text) {
        StringBuilder out = new StringBuilder();
        for (String block : text.split("\n\n")) {
            out.append("<p style=\"margin:0 0 12px;line-height:1.5\">")
                .append(esc(block).replace("\n", "<br>")).append("</p>");
        }
        return out.toString();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private void push(Claimed d, Notification n, NotificationPreferences p) {
        if (!push.enabled() || !p.pushEnabled()) {
            deliveries.cancel(d.id(), "Push desactivado");
            return;
        }
        List<PushSubscription> devices = subscriptions.of(n.recipientUserId());
        byte[] payload = pushPayload(n);
        boolean delivered = false;
        String error = null;
        for (PushSubscription device : devices) {
            try {
                if (push.send(device, payload) == PushSender.Result.OK) {
                    delivered = true;
                } else {
                    subscriptions.deleteById(device.id()); // el navegador ya no la tiene
                }
            } catch (PushFailedException e) {
                error = e.getMessage();
            }
        }
        if (delivered) {
            deliveries.markSent(d.id(), clock.instant());
        } else if (error == null) {
            deliveries.cancel(d.id(), "Sin dispositivos");
        } else {
            throw new PushFailedException(error);
        }
    }

    byte[] pushPayload(Notification n) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", n.title());
        body.put("body", n.body());
        body.put("link", n.link());
        body.put("tag", n.id().toString());
        return json.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
    }

    private void failed(Claimed d, RuntimeException e) {
        String error = truncate(e.getClass().getSimpleName() + ": " + e.getMessage());
        Optional<Duration> wait = Delivery.retryDelay(d.attempts());
        if (wait.isPresent()) {
            log.warn("Envío {} por {} fallido (intento {}): {}", d.id(), d.channel(), d.attempts(), error);
            deliveries.retry(d.id(), clock.instant().plus(wait.get()), error);
        } else {
            log.error("Envío {} por {} FALLIDO tras {} intentos: {}", d.id(), d.channel(), d.attempts(), error);
            deliveries.fail(d.id(), error);
        }
    }

    private static String truncate(String s) {
        return s.length() <= 500 ? s : s.substring(0, 500);
    }
}
