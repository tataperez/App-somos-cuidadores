package com.somoscuidadores.pv.notifications.application.port.output;

import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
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

    /** Lo oculta a su destinatario (y lo da por leído). @return false si no existe o no es de esa persona */
    boolean delete(UUID id, UUID recipientUserId, Instant now);

    void deleteRead(UUID recipientUserId, Instant now);

    /** Oculta a todos sus destinatarios los avisos de ese servicio y tipos. */
    void retract(UUID serviceId, java.util.Collection<NotificationKind> kinds, Instant now);

    void retractByKey(String dedupeKey, Instant now);

    /**
     * Borra los avisos leídos antes de {@code readBefore} y todos los creados antes de {@code createdBefore}
     * (con sus envíos), salvo los que aún tienen un envío pendiente. @return cuántos se han borrado
     */
    int purge(Instant readBefore, Instant createdBefore);
}
