package com.somoscuidadores.pv.notifications.application.port.output;

import com.somoscuidadores.pv.notifications.domain.model.NotificationPreferences;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PreferenceRepository {

    Optional<NotificationPreferences> find(UUID userId);

    void save(NotificationPreferences preferences, Instant now);
}
