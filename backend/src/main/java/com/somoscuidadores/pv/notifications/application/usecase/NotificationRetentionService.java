package com.somoscuidadores.pv.notifications.application.usecase;

import com.somoscuidadores.pv.notifications.application.port.input.PurgeNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.output.ContactEmailRepository;
import com.somoscuidadores.pv.notifications.application.port.output.NotificationRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plazos de conservación de los avisos: los leídos se borran a los {@code read-days} días de leerse y cualquier aviso
 * (leído o no) a los {@code max-days} días de crearse. Los que aún tienen un envío pendiente se conservan.
 * El registro de auditoría no se toca: es independiente de los avisos.
 */
@Service
public class NotificationRetentionService implements PurgeNotificationsUseCase {

    private final NotificationRepository notifications;
    private final ContactEmailRepository contactEmails;
    private final Clock clock;
    private final Duration readRetention;
    private final Duration maxRetention;

    public NotificationRetentionService(NotificationRepository notifications, ContactEmailRepository contactEmails,
                                        Clock clock,
                                        @Value("${app.notifications.retention.read-days:90}") int readDays,
                                        @Value("${app.notifications.retention.max-days:365}") int maxDays) {
        if (readDays < 1 || maxDays < readDays) {
            throw new IllegalArgumentException("Plazos de conservación de avisos no válidos");
        }
        this.notifications = notifications;
        this.contactEmails = contactEmails;
        this.clock = clock;
        this.readRetention = Duration.ofDays(readDays);
        this.maxRetention = Duration.ofDays(maxDays);
    }

    @Override
    @Transactional
    public Result purge() {
        Instant now = clock.instant();
        Instant oldest = now.minus(maxRetention);
        return new Result(notifications.purge(now.minus(readRetention), oldest), contactEmails.purge(oldest));
    }
}
