package com.somoscuidadores.pv.clients.domain.model;

import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Persona mayor que recibe el cuidado. Pertenece a un cliente; su dirección es donde se presta el servicio. */
public record CareRecipient(UUID id, UUID clientId, CareRecipientData data, RecordStatus status, Instant createdAt,
                            long version) {

    public CareRecipient {
        Objects.requireNonNull(id);
        Objects.requireNonNull(clientId);
        Objects.requireNonNull(data);
        Objects.requireNonNull(status);
    }

    public static CareRecipient create(UUID clientId, CareRecipientData data, Instant now) {
        return new CareRecipient(UUID.randomUUID(), clientId, data, RecordStatus.ACTIVO, now, 0);
    }

    public CareRecipient withData(CareRecipientData newData) {
        return new CareRecipient(id, clientId, newData, status, createdAt, version);
    }

    public CareRecipient withStatus(RecordStatus newStatus) {
        return new CareRecipient(id, clientId, data, newStatus, createdAt, version);
    }
}
