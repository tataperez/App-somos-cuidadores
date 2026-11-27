package com.somoscuidadores.pv.audit.domain.model;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Evento de auditoría (regla 10). {@code changes} nunca debe contener secretos (contraseñas, tokens).
 *
 * @param actorUserId usuario que realiza la acción; {@code null} si es anónimo (p. ej. login fallido)
 * @param actorLabel  identificador textual en el momento del evento (email)
 * @param action      verbo en mayúsculas: LOGIN_OK, LOGIN_FALLIDO, USUARIO_CREADO...
 */
public record AuditEvent(
        UUID actorUserId,
        String actorLabel,
        String action,
        String entityType,
        String entityId,
        Map<String, Object> changes,
        String ipAddress) {

    public AuditEvent {
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(entityType, "entityType");
        changes = changes == null ? Map.of() : Map.copyOf(changes);
    }
}
