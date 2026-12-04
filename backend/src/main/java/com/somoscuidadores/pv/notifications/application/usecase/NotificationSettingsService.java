package com.somoscuidadores.pv.notifications.application.usecase;

import com.somoscuidadores.pv.identity.application.port.input.UserDirectoryUseCase;
import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.notifications.application.port.input.NotificationSettingsUseCase;
import com.somoscuidadores.pv.notifications.application.port.output.EmailSender;
import com.somoscuidadores.pv.notifications.application.port.output.PreferenceRepository;
import com.somoscuidadores.pv.notifications.application.port.output.PushSender;
import com.somoscuidadores.pv.notifications.application.port.output.PushSubscriptionRepository;
import com.somoscuidadores.pv.notifications.domain.model.NotificationPreferences;
import com.somoscuidadores.pv.notifications.domain.model.PushSubscription;
import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.exception.NotFoundException;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationSettingsService implements NotificationSettingsUseCase {

    private final PreferenceRepository preferences;
    private final PushSubscriptionRepository subscriptions;
    private final ObjectProvider<EmailSender> email;
    private final PushSender push;
    private final UserDirectoryUseCase users;
    private final Clock clock;

    public NotificationSettingsService(PreferenceRepository preferences, PushSubscriptionRepository subscriptions,
                                       ObjectProvider<EmailSender> email, PushSender push,
                                       UserDirectoryUseCase users, Clock clock) {
        this.preferences = preferences;
        this.subscriptions = subscriptions;
        this.email = email;
        this.push = push;
        this.users = users;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Settings settings(Actor actor) {
        NotificationPreferences p = preferences.find(actor.userId())
            .orElseGet(() -> NotificationPreferences.defaults(actor.userId()));
        String accountEmail = users.contact(actor.userId())
            .orElseThrow(() -> new NotFoundException("usuario-no-encontrado", "El usuario no existe."))
            .email();
        return new Settings(p.emailEnabled(), p.pushEnabled(), p.email(), accountEmail,
            email.getIfAvailable() != null, push.enabled(), subscriptions.of(actor.userId()).size());
    }

    @Override
    @Transactional
    public Settings update(Actor actor, boolean emailEnabled, boolean pushEnabled, String alternative) {
        String clean = alternative == null || alternative.isBlank() ? null : new EmailAddress(alternative).value();
        preferences.save(new NotificationPreferences(actor.userId(), emailEnabled, pushEnabled, clean),
            clock.instant());
        return settings(actor);
    }

    @Override
    public String pushPublicKey() {
        return push.enabled() ? push.publicKey() : null;
    }

    @Override
    @Transactional
    public void subscribe(Actor actor, String endpoint, String p256dh, String auth, String userAgent) {
        if (!push.enabled()) {
            throw new BusinessRuleException("push-no-disponible", "Los avisos push no están configurados en el servidor.");
        }
        if (endpoint == null || !push.accepts(endpoint)) {
            throw new InvalidInputException("push-suscripcion-invalida", "La suscripción push no es válida.");
        }
        subscriptions.save(PushSubscription.create(actor.userId(), endpoint, p256dh, auth, userAgent,
            clock.instant()));
    }

    @Override
    @Transactional
    public void unsubscribe(Actor actor, String endpoint) {
        if (endpoint != null) {
            subscriptions.delete(actor.userId(), endpoint);
        }
    }
}
