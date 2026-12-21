package com.somoscuidadores.pv.notifications.application.port.output;

import com.somoscuidadores.pv.notifications.domain.model.Delivery.Channel;
import com.somoscuidadores.pv.notifications.domain.model.Notification;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/** Cola de envíos por correo y push («outbox»). */
public interface DeliveryRepository {

    /** Apunta un envío pendiente (si ya existe para ese aviso y canal, no hace nada). */
    default void insert(UUID id, UUID notificationId, Channel channel, Instant due) {
        insert(id, notificationId, channel, due, null);
    }

    /** @param privateNote texto solo para el correo; se borra al enviarlo, cancelarlo o darlo por fallido */
    void insert(UUID id, UUID notificationId, Channel channel, Instant due, String privateNote);

    /**
     * Reserva hasta {@code limit} envíos vencidos: suma un intento y los aparta hasta {@code leaseUntil} para que
     * otra instancia no los coja (SELECT ... FOR UPDATE SKIP LOCKED).
     */
    java.util.List<Claimed> claimDue(Instant now, Instant leaseUntil, int limit);

    void markSent(UUID id, Instant now);

    /** Sigue pendiente: se reintentará en {@code next}. */
    void retry(UUID id, Instant next, String error);

    void fail(UUID id, String error);

    void cancel(UUID id, String reason);

    /** Cancela los pendientes de avisos de ese servicio y tipos. @return cuántos */
    int cancelPending(UUID serviceId, Collection<NotificationKind> kinds, String reason);

    int cancelPendingByKey(String dedupeKey, String reason);

    /** Último envío por correo de un aviso de ese tipo a esa persona (para mostrar a la oficina si llegó). */
    java.util.Optional<EmailDelivery> latestEmail(UUID userId, NotificationKind kind);

    record EmailDelivery(String status, Instant requestedAt, Instant sentAt, String lastError, int attempts) {
    }

    record Claimed(UUID id, Channel channel, int attempts, Notification notification, String privateNote) {

        public Claimed(UUID id, Channel channel, int attempts, Notification notification) {
            this(id, channel, attempts, notification, null);
        }

        @Override
        public String toString() {
            return "Claimed[id=" + id + ", channel=" + channel + ", attempts=" + attempts + "]";
        }
    }
}
