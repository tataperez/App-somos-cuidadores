package com.somoscuidadores.pv.audit.application.port.output;

import com.somoscuidadores.pv.audit.domain.model.AuditEvent;

public interface AuditLogRepository {

    void append(AuditEvent event);
}
