package com.somoscuidadores.pv.notifications.application.port.output;

import com.somoscuidadores.pv.notifications.domain.model.PushSubscription;

/** Web Push (estándar, con claves VAPID). Desactivado si no hay claves configuradas. */
public interface PushSender {

    boolean enabled();

    /** Clave pública VAPID (Base64 URL) que el navegador necesita para suscribirse; null si está desactivado. */
    String publicKey();

    /** Solo se aceptan servicios push conocidos (evita que el servidor llame a direcciones arbitrarias). */
    boolean accepts(String endpoint);

    /**
     * @return OK si el servicio push lo aceptó; GONE si la suscripción ya no existe (hay que borrarla)
     * @throws PushFailedException si falla y conviene reintentar
     */
    Result send(PushSubscription subscription, byte[] payload);

    enum Result { OK, GONE }

    class PushFailedException extends RuntimeException {
        public PushFailedException(String message) {
            super(message);
        }
    }
}
