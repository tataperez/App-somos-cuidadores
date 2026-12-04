package com.somoscuidadores.pv.notifications.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Cómo quiere recibir los avisos cada persona. Por defecto: correo sí (al de su cuenta) y push sí en los
 * dispositivos donde lo haya activado. {@code email} es un correo alternativo solo para avisos (o null).
 */
public record NotificationPreferences(UUID userId, boolean emailEnabled, boolean pushEnabled, String email) {

    public NotificationPreferences {
        Objects.requireNonNull(userId);
    }

    public static NotificationPreferences defaults(UUID userId) {
        return new NotificationPreferences(userId, true, true, null);
    }
}
