package com.somoscuidadores.pv.notifications.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

/**
 * Un navegador o móvil con push activado. {@code p256dh} es la clave pública P-256 del navegador (65 bytes sin
 * comprimir) y {@code auth} su secreto de 16 bytes, ambos en Base64 URL, tal como los da la Push API.
 */
public record PushSubscription(UUID id, UUID userId, String endpoint, String p256dh, String auth, String userAgent,
                               Instant createdAt) {

    public PushSubscription {
        Objects.requireNonNull(id);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(endpoint);
        if (endpoint.length() > 1000) {
            throw new InvalidInputException("push-suscripcion-invalida", "La suscripción push no es válida.");
        }
        byte[] key = decode(p256dh);
        byte[] secret = decode(auth);
        if (key.length != 65 || key[0] != 0x04 || secret.length != 16) {
            throw new InvalidInputException("push-suscripcion-invalida", "La suscripción push no es válida.");
        }
        userAgent = userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), 300));
    }

    public static PushSubscription create(UUID userId, String endpoint, String p256dh, String auth, String userAgent,
                                          Instant now) {
        return new PushSubscription(UUID.randomUUID(), userId, endpoint, p256dh, auth, userAgent, now);
    }

    public byte[] publicKey() {
        return decode(p256dh);
    }

    public byte[] authSecret() {
        return decode(auth);
    }

    private static byte[] decode(String b64) {
        try {
            return Base64.getUrlDecoder().decode(Objects.requireNonNull(b64).strip());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidInputException("push-suscripcion-invalida", "La suscripción push no es válida.");
        }
    }
}
