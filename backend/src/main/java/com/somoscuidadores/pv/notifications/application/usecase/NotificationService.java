package com.somoscuidadores.pv.notifications.application.usecase;

import com.somoscuidadores.pv.identity.application.port.input.UserDirectoryUseCase;
import com.somoscuidadores.pv.identity.domain.model.Permission;
import com.somoscuidadores.pv.notifications.application.port.input.MyNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.output.NotificationRepository;
import com.somoscuidadores.pv.notifications.domain.model.Notification;
import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Avisos dentro de la aplicación. En la Fase 9 el correo y el push saldrán de estos mismos avisos. */
@Service
public class NotificationService implements SendNotificationsUseCase, MyNotificationsUseCase {

    static final int MAX_LIMIT = 100;

    private final NotificationRepository notifications;
    private final UserDirectoryUseCase users;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, UserDirectoryUseCase users, Clock clock) {
        this.notifications = notifications;
        this.users = users;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void send(Collection<UUID> recipientUserIds, Message m) {
        Instant now = clock.instant();
        for (UUID recipient : new LinkedHashSet<>(recipientUserIds)) {
            if (recipient != null) {
                notifications.insertIfAbsent(Notification.create(recipient, m.kind(), m.title(), m.body(), m.link(),
                    m.serviceId(), m.dedupeKey(), now));
            }
        }
    }

    @Override
    @Transactional
    public void sendToOffice(Message m) {
        send(users.activeUsersWith(Permission.SERVICIOS_GESTIONAR), m);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Notification> mine(Actor actor, int limit) {
        return notifications.latest(actor.userId(), Math.max(1, Math.min(limit, MAX_LIMIT)));
    }

    @Override
    @Transactional(readOnly = true)
    public long unreadCount(Actor actor) {
        return notifications.unreadCount(actor.userId());
    }

    @Override
    @Transactional
    public void markRead(UUID notificationId, Actor actor) {
        // Un aviso de otra persona se trata como inexistente
        if (!notifications.markRead(Objects.requireNonNull(notificationId), actor.userId(), clock.instant())) {
            throw new NotFoundException("aviso-no-encontrado", "El aviso no existe.");
        }
    }

    @Override
    @Transactional
    public void markAllRead(Actor actor) {
        notifications.markAllRead(actor.userId(), clock.instant());
    }
}
