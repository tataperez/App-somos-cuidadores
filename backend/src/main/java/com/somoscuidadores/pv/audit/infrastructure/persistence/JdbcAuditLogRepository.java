package com.somoscuidadores.pv.audit.infrastructure.persistence;

import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase.AuditEntry;
import com.somoscuidadores.pv.audit.application.port.output.AuditLogRepository;
import java.util.List;
import java.util.Map;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Inserción en {@code audit_log} (append-only: la base de datos rechaza UPDATE/DELETE). */
@Repository
class JdbcAuditLogRepository implements AuditLogRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcAuditLogRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void append(AuditEvent e) {
        jdbc.sql("""
                insert into audit_log (actor_user_id, actor_label, action, entity_type, entity_id, changes, ip_address)
                values (:actor, :label, :action, :entityType, :entityId, cast(:changes as jsonb), cast(:ip as inet))
                """)
            .param("actor", e.actorUserId())
            .param("label", e.actorLabel())
            .param("action", e.action())
            .param("entityType", e.entityType())
            .param("entityId", e.entityId())
            .param("changes", e.changes().isEmpty() ? null : json.writeValueAsString(e.changes()))
            .param("ip", e.ipAddress())
            .update();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<AuditEntry> findByEntity(String entityType, String entityId) {
        return jdbc.sql("""
                select occurred_at, actor_label, action, changes::text as changes from audit_log
                where entity_type = :type and entity_id = :id order by occurred_at, id
                """)
            .param("type", entityType).param("id", entityId)
            .query((rs, n) -> new AuditEntry(rs.getTimestamp("occurred_at").toInstant(), rs.getString("actor_label"),
                rs.getString("action"),
                rs.getString("changes") == null ? Map.of() : json.readValue(rs.getString("changes"), Map.class)))
            .list();
    }
}
