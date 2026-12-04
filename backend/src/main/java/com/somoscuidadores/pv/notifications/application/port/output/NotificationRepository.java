package com.somoscuidadores.pv.notifications.application.port.output;

import com.somoscuidadores.pv.notifications.domain.model.Notification;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface NotificationRepository {

    /** Inserta salvo que ya exista (mismo destinatario y clave). @return true si se ha insertado */
    boolean insertIfAbsent(Notification notification);

    List<Notification> latest(UUID recipientUserId, int limit);

    long unreadCount(UUID recipientUserId);

    /** @return false si no existe o no es de esa persona */
    boolean markRead(UUID id, UUID recipientUserId, Instant now);

    void markAllRead(UUID recipientUserId, Instant now);
}
