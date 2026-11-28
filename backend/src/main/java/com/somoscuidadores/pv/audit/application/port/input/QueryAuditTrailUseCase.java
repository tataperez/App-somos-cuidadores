package com.somoscuidadores.pv.audit.application.port.input;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Historial de cambios de una entidad concreta (p. ej. un servicio), del más antiguo al más reciente. */
public interface QueryAuditTrailUseCase {

    List<AuditEntry> trail(String entityType, String entityId);

    record AuditEntry(Instant occurredAt, String actorLabel, String action, Map<String, Object> changes) {
    }
}
