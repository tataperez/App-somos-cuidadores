package com.somoscuidadores.pv.notifications.application.port.output;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Cola de correos a personas sin cuenta en la app (p. ej. clientes), con la misma lógica de reintentos que
 * {@link DeliveryRepository}.
 */
public interface ContactEmailRepository {

    /** Apunta el correo; si ya existe uno con la misma dirección y clave, no hace nada. @return si se apuntó */
    boolean insertIfAbsent(PendingEmail email, Instant due);

    /** Reserva hasta {@code limit} correos vencidos (suma un intento; SELECT ... FOR UPDATE SKIP LOCKED). */
    List<ClaimedEmail> claimDue(Instant now, Instant leaseUntil, int limit);

    void markSent(UUID id, Instant now);

    void retry(UUID id, Instant next, String error);

    void fail(UUID id, String error);

    /** Borra los correos ya resueltos (enviados, fallidos o cancelados) creados antes de esa fecha. */
    int purge(Instant createdBefore);

    record PendingEmail(UUID id, String to, String name, String subject, String body, UUID serviceId,
                        String dedupeKey) {
    }

    record ClaimedEmail(UUID id, String to, String name, String subject, String body, int attempts) {
    }
}
