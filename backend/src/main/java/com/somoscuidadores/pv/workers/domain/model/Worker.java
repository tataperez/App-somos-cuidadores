package com.somoscuidadores.pv.workers.domain.model;

import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Ficha del trabajador. {@code userId} enlaza con su usuario de la aplicación (rol TRABAJADOR), si lo tiene.
 */
public record Worker(UUID id, UUID userId, WorkerData data, RecordStatus status, Instant createdAt, long version) {

    public Worker {
        Objects.requireNonNull(id);
        Objects.requireNonNull(data);
        Objects.requireNonNull(status);
    }

    public static Worker create(WorkerData data, Instant now) {
        return new Worker(UUID.randomUUID(), null, data, RecordStatus.ACTIVO, now, 0);
    }

    public boolean hasAccess() {
        return userId != null;
    }

    public Worker withData(WorkerData newData) {
        return new Worker(id, userId, newData, status, createdAt, version);
    }

    public Worker withStatus(RecordStatus newStatus) {
        return new Worker(id, userId, data, newStatus, createdAt, version);
    }

    public Worker withUser(UUID newUserId) {
        return new Worker(id, newUserId, data, status, createdAt, version);
    }
}
