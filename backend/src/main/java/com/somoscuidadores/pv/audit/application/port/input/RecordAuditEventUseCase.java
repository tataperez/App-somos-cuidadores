package com.somoscuidadores.pv.audit.application.port.input;

import com.somoscuidadores.pv.audit.domain.model.AuditEvent;

/** Puerto de entrada del módulo audit: lo usan los demás módulos para registrar cambios. */
public interface RecordAuditEventUseCase {

    /** Registra el evento en la transacción en curso (si se deshace la operación, también la auditoría). */
    void record(AuditEvent event);
}
