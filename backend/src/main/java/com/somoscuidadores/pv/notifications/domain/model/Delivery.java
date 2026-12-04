package com.somoscuidadores.pv.notifications.domain.model;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** Envío de un aviso por un canal externo (correo o push), con reintentos. */
public final class Delivery {

    /** Espera antes de cada reintento: tras el 1.er intento fallido 1 min, luego 5 min, 30 min, 2 h y 6 h. */
    static final List<Duration> BACKOFF = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5),
        Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6));

    /** Intentos en total antes de darlo por FALLIDO. */
    public static final int MAX_ATTEMPTS = BACKOFF.size() + 1;

    private Delivery() {
    }

    public enum Channel { CORREO, PUSH }

    public enum Status { PENDIENTE, ENVIADO, FALLIDO, CANCELADO }

    /**
     * Cuánto esperar tras el intento número {@code attemptsDone} fallido; vacío si no quedan intentos.
     */
    public static Optional<Duration> retryDelay(int attemptsDone) {
        if (attemptsDone < 1 || attemptsDone >= MAX_ATTEMPTS) {
            return Optional.empty();
        }
        return Optional.of(BACKOFF.get(attemptsDone - 1));
    }
}
