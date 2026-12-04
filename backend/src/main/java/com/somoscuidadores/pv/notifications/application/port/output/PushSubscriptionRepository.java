package com.somoscuidadores.pv.notifications.application.port.output;

import com.somoscuidadores.pv.notifications.domain.model.PushSubscription;
import java.util.List;
import java.util.UUID;

public interface PushSubscriptionRepository {

    List<PushSubscription> of(UUID userId);

    boolean any(UUID userId);

    /** Alta o actualización por endpoint (si el navegador cambia de persona, pasa a la nueva). */
    void save(PushSubscription subscription);

    /** @return true si existía y era de esa persona */
    boolean delete(UUID userId, String endpoint);

    void deleteById(UUID id);
}
