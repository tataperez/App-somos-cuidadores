package com.somoscuidadores.pv.audit.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase;
import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import java.util.List;
import com.somoscuidadores.pv.audit.application.port.output.AuditLogRepository;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService implements RecordAuditEventUseCase, QueryAuditTrailUseCase {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AuditEvent event) {
        repository.append(event);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AuditEntry> trail(String entityType, String entityId) {
        return repository.findByEntity(entityType, entityId);
    }
}
