package com.somoscuidadores.pv.notifications.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.Actor;

/** Cómo recibe los avisos la persona que ha iniciado sesión: correo, push y dispositivos. */
public interface NotificationSettingsUseCase {

    Settings settings(Actor actor);

    /** @param email correo alternativo solo para avisos; vacío = el de la cuenta */
    Settings update(Actor actor, boolean emailEnabled, boolean pushEnabled, String email);

    /** Clave pública VAPID para suscribirse; null si el push no está configurado en el servidor. */
    String pushPublicKey();

    void subscribe(Actor actor, String endpoint, String p256dh, String auth, String userAgent);

    void unsubscribe(Actor actor, String endpoint);

    /**
     * @param emailAvailable el servidor tiene correo configurado
     * @param pushAvailable  el servidor tiene push configurado
     * @param devices        dispositivos con push activado
     */
    record Settings(boolean emailEnabled, boolean pushEnabled, String email, String accountEmail,
                    boolean emailAvailable, boolean pushAvailable, int devices) {
    }
}
