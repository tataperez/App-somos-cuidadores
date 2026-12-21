package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.scheduling.domain.exception.OfferNotAvailableException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Asignación de un trabajador a un servicio, directa o como propuesta que el trabajador acepta o rechaza. */
public record Assignment(UUID id, UUID serviceId, UUID workerId, AssignmentSource source, AssignmentStatus status,
                         String responseNote, Instant respondedAt, UUID createdBy, Instant createdAt,
                         Instant closedAt) {

    public Assignment {
        Objects.requireNonNull(id);
        Objects.requireNonNull(serviceId);
        Objects.requireNonNull(workerId);
        Objects.requireNonNull(source);
        Objects.requireNonNull(status);
    }

    public static Assignment direct(UUID serviceId, UUID workerId, UUID by, Instant now) {
        return new Assignment(UUID.randomUUID(), serviceId, workerId, AssignmentSource.DIRECTA,
            AssignmentStatus.ACTIVA, null, null, by, now, null);
    }

    public static Assignment proposal(UUID serviceId, UUID workerId, UUID by, Instant now) {
        return new Assignment(UUID.randomUUID(), serviceId, workerId, AssignmentSource.OFERTA,
            AssignmentStatus.PROPUESTA, null, null, by, now, null);
    }

    public boolean isOpen() {
        return status == AssignmentStatus.PROPUESTA || status == AssignmentStatus.ACTIVA;
    }

    public Assignment accept(String note, Instant now) {
        requireProposal();
        return new Assignment(id, serviceId, workerId, source, AssignmentStatus.ACTIVA,
            Fields.optional(note, "La nota", 500), now, createdBy, createdAt, null);
    }

    public Assignment reject(String note, Instant now) {
        requireProposal();
        return new Assignment(id, serviceId, workerId, source, AssignmentStatus.RECHAZADA,
            Fields.optional(note, "El motivo", 500), now, createdBy, createdAt, now);
    }

    /** Propuesta que deja de estar disponible (otro trabajador aceptó o la oficina asignó a otra persona). */
    public Assignment withdraw(Instant now) {
        requireProposal();
        return close(AssignmentStatus.RETIRADA, now);
    }

    /** El trabajador ya no puede hacer el servicio que tenía: queda en el historial con su motivo. */
    public Assignment giveUp(String reason, Instant now) {
        if (status != AssignmentStatus.ACTIVA) {
            throw new OfferNotAvailableException();
        }
        String why = Fields.required(reason, "El motivo", 500);
        if (why.length() < 5) {
            throw new com.somoscuidadores.pv.shared.domain.exception.InvalidInputException("motivo-corto",
                "Explica brevemente por qué no puedes hacer el servicio.");
        }
        return new Assignment(id, serviceId, workerId, source, AssignmentStatus.DESISTIDA, why, now, createdBy,
            createdAt, now);
    }

    /** Desasignación o cancelación del servicio. */
    public Assignment annul(Instant now) {
        return close(AssignmentStatus.ANULADA, now);
    }

    private Assignment close(AssignmentStatus s, Instant now) {
        return new Assignment(id, serviceId, workerId, source, s, responseNote, respondedAt, createdBy, createdAt,
            now);
    }

    private void requireProposal() {
        if (status != AssignmentStatus.PROPUESTA) {
            throw new OfferNotAvailableException();
        }
    }
}
