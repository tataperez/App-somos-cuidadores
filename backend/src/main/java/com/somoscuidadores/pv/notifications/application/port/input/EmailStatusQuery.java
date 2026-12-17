package com.somoscuidadores.pv.notifications.application.port.input;

import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Si un correo concreto (p. ej. la bienvenida) llegó a salir: para que la oficina sepa si puede contar con él. */
public interface EmailStatusQuery {

    Optional<EmailStatus> latestEmail(UUID userId, NotificationKind kind);

    /**
     * @param status    PENDIENTE (en cola o reintentando), ENVIADO, FALLIDO o CANCELADO
     * @param lastError motivo del último fallo (sin datos personales: lo da el proveedor de correo)
     */
    record EmailStatus(String status, Instant requestedAt, Instant sentAt, String lastError, int attempts) {
    }
}
