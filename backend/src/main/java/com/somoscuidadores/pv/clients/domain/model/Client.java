package com.somoscuidadores.pv.clients.domain.model;

import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Cliente: persona o entidad que contrata y paga los servicios. */
public record Client(UUID id, ClientData data, RecordStatus status, Instant createdAt, long version) {

    public Client {
        Objects.requireNonNull(id);
        Objects.requireNonNull(data);
        Objects.requireNonNull(status);
    }

    public static Client create(ClientData data, Instant now) {
        return new Client(UUID.randomUUID(), data, RecordStatus.ACTIVO, now, 0);
    }

    public Client withData(ClientData newData) {
        return new Client(id, newData, status, createdAt, version);
    }

    public Client withStatus(RecordStatus newStatus) {
        return new Client(id, data, newStatus, createdAt, version);
    }
}
