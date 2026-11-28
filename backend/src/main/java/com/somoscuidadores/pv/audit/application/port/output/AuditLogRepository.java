package com.somoscuidadores.pv.audit.application.port.output;

import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase.AuditEntry;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import java.util.List;

public interface AuditLogRepository {

    void append(AuditEvent event);

    List<AuditEntry> findByEntity(String entityType, String entityId);
}
