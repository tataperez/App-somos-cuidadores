package com.somoscuidadores.pv.notifications.application.usecase;

import com.somoscuidadores.pv.notifications.application.port.input.EmailStatusQuery;
import com.somoscuidadores.pv.notifications.application.port.output.ContactEmailRepository;
import com.somoscuidadores.pv.notifications.application.port.output.ContactEmailRepository.PendingEmail;
import com.somoscuidadores.pv.identity.application.port.input.UserDirectoryUseCase;
import com.somoscuidadores.pv.identity.domain.model.Permission;
import com.somoscuidadores.pv.notifications.application.port.input.MyNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.output.DeliveryRepository;
import com.somoscuidadores.pv.notifications.application.port.output.EmailSender;
import com.somoscuidadores.pv.notifications.application.port.output.NotificationRepository;
import com.somoscuidadores.pv.notifications.application.port.output.PreferenceRepository;
import com.somoscuidadores.pv.notifications.application.port.output.PushSender;
import com.somoscuidadores.pv.notifications.application.port.output.PushSubscriptionRepository;
import com.somoscuidadores.pv.notifications.domain.model.Delivery.Channel;
import com.somoscuidadores.pv.notifications.domain.model.Notification;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import com.somoscuidadores.pv.notifications.domain.model.NotificationPreferences;
import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Avisos: se guardan en la app y, en la misma transacción, se apuntan sus envíos por correo y push según las
 * preferencias de cada persona (patrón «outbox»). {@link DeliveryService} los entrega después con reintentos.
 */
@Service
public class NotificationService implements SendNotificationsUseCase, MyNotificationsUseCase, EmailStatusQuery {

    static final int MAX_LIMIT = 100;

    private final NotificationRepository notifications;
    private final DeliveryRepository deliveries;
    private final ContactEmailRepository contactEmails;
    private final PreferenceRepository preferences;
    private final PushSubscriptionRepository subscriptions;
    private final ObjectProvider<EmailSender> email;
    private final PushSender push;
    private final UserDirectoryUseCase users;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, DeliveryRepository deliveries,
                               ContactEmailRepository contactEmails, PreferenceRepository preferences, PushSubscriptionRepository subscriptions,
                               ObjectProvider<EmailSender> email, PushSender push, UserDirectoryUseCase users,
                               Clock clock) {
        this.notifications = notifications;
        this.deliveries = deliveries;
        this.contactEmails = contactEmails;
        this.preferences = preferences;
        this.subscriptions = subscriptions;
        this.email = email;
        this.push = push;
        this.users = users;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void send(Collection<UUID> recipientUserIds, Message m) {
        Instant now = clock.instant();
        for (UUID recipient : new LinkedHashSet<>(recipientUserIds)) {
            if (recipient == null) {
                continue;
            }
            Notification n = Notification.create(recipient, m.kind(), m.title(), m.body(), m.link(), m.serviceId(),
                m.dedupeKey(), now);
            if (notifications.insertIfAbsent(n)) {
                scheduleDeliveries(n, m.emailOnlyNote(), now);
            }
        }
    }

    private void scheduleDeliveries(Notification n, String emailOnlyNote, Instant now) {
        NotificationPreferences p = preferences.find(n.recipientUserId())
            .orElseGet(() -> NotificationPreferences.defaults(n.recipientUserId()));
        boolean mustEmail = emailOnlyNote != null; // p. ej. la contraseña inicial: solo llega por correo
        if (n.kind().byEmail() && (p.emailEnabled() || mustEmail) && email.getIfAvailable() != null) {
            deliveries.insert(UUID.randomUUID(), n.id(), Channel.CORREO, now, emailOnlyNote);
        }
        if (p.pushEnabled() && push.enabled() && subscriptions.any(n.recipientUserId())) {
            deliveries.insert(UUID.randomUUID(), n.id(), Channel.PUSH, now);
        }
    }

    /** Hay proveedor de correo configurado (si no, un texto solo para el correo no llegaría a nadie). */
    @Override
    public boolean emailAvailable() {
        return email.getIfAvailable() != null;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EmailStatus> latestEmail(UUID userId, NotificationKind kind) {
        return deliveries.latestEmail(userId, kind)
            .map(d -> new EmailStatus(d.status(), d.requestedAt(), d.sentAt(), d.lastError(), d.attempts()));
    }

    @Override
    @Transactional
    public void emailContact(ContactMessage m) {
        if (email.getIfAvailable() == null || m.to() == null || m.to().isBlank()) {
            return; // sin correo configurado no se apunta nada (como en los avisos a usuarios)
        }
        contactEmails.insertIfAbsent(new PendingEmail(UUID.randomUUID(), m.to().strip(), m.name(), m.subject(),
            m.body(), m.serviceId(), m.dedupeKey()), clock.instant());
    }

    @Override
    @Transactional
    public void sendToOffice(Message m) {
        send(users.activeUsersWith(Permission.SERVICIOS_GESTIONAR), m);
    }

    @Override
    @Transactional
    public void cancelPending(UUID serviceId, NotificationKind... kinds) {
        if (serviceId != null && kinds.length > 0) {
            deliveries.cancelPending(serviceId, List.of(kinds), "Ya no es necesario");
        }
    }

    @Override
    @Transactional
    public void retract(UUID serviceId, NotificationKind... kinds) {
        if (serviceId != null && kinds.length > 0) {
            deliveries.cancelPending(serviceId, List.of(kinds), "Aviso retirado: el servicio ha cambiado");
            notifications.retract(serviceId, List.of(kinds), clock.instant());
        }
    }

    @Override
    @Transactional
    public void retractByKey(String dedupeKey) {
        if (dedupeKey != null && !dedupeKey.isBlank()) {
            deliveries.cancelPendingByKey(dedupeKey, "Aviso retirado: ya se ha gestionado");
            notifications.retractByKey(dedupeKey, clock.instant());
        }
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

    @Override
    @Transactional
    public void delete(UUID notificationId, Actor actor) {
        if (!notifications.delete(Objects.requireNonNull(notificationId), actor.userId(), clock.instant())) {
            throw new NotFoundException("aviso-no-encontrado", "El aviso no existe.");
        }
    }

    @Override
    @Transactional
    public void deleteRead(Actor actor) {
        notifications.deleteRead(actor.userId(), clock.instant());
    }
}
