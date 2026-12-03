package com.somoscuidadores.pv.notifications.domain.model;

import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Aviso a una persona usuaria. {@code dedupeKey} identifica el hecho que lo origina (p. ej. una propuesta concreta):
 * con la misma clave y destinatario solo se guarda una vez.
 */
public record Notification(UUID id, UUID recipientUserId, NotificationKind kind, String title, String body,
                           String link, UUID serviceId, String dedupeKey, Instant createdAt, Instant readAt) {

    public Notification {
        Objects.requireNonNull(id);
        Objects.requireNonNull(recipientUserId);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(dedupeKey);
        title = Fields.required(title, "El título", 200);
        body = Fields.required(body, "El texto", 1000);
    }

    public static Notification create(UUID recipient, NotificationKind kind, String title, String body, String link,
                                      UUID serviceId, String dedupeKey, Instant now) {
        return new Notification(UUID.randomUUID(), recipient, kind, title, body, link, serviceId, dedupeKey, now, null);
    }
}
