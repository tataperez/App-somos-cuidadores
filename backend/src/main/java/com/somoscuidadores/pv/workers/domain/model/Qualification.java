package com.somoscuidadores.pv.workers.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Habilitación del trabajador (titulación, certificado o permiso), con caducidad opcional. */
public record Qualification(UUID id, UUID workerId, QualificationType type, String description, LocalDate issuedOn,
                            LocalDate expiresOn, Instant createdAt) {

    /** Días de antelación con los que se avisa de una caducidad próxima. */
    public static final int EXPIRY_WARNING_DAYS = 30;

    public Qualification {
        Objects.requireNonNull(id);
        Objects.requireNonNull(workerId);
        Objects.requireNonNull(type);
    }

    public static Qualification create(UUID workerId, QualificationType type, String description, LocalDate issuedOn,
                                       LocalDate expiresOn, LocalDate today, Instant now) {
        if (type == null) {
            throw new InvalidInputException("campo-obligatorio", "El tipo de habilitación es obligatorio.");
        }
        String desc = type == QualificationType.OTRA
            ? Fields.required(description, "La descripción", 200)
            : Fields.optional(description, "La descripción", 200);
        if (issuedOn != null && issuedOn.isAfter(today)) {
            throw new InvalidInputException("fecha-invalida", "La fecha de obtención no puede ser futura.");
        }
        if (issuedOn != null && expiresOn != null && expiresOn.isBefore(issuedOn)) {
            throw new InvalidInputException("fecha-invalida", "La caducidad no puede ser anterior a la obtención.");
        }
        return new Qualification(UUID.randomUUID(), workerId, type, desc, issuedOn, expiresOn, now);
    }

    public boolean isExpired(LocalDate today) {
        return expiresOn != null && expiresOn.isBefore(today);
    }

    public boolean expiresSoon(LocalDate today) {
        return expiresOn != null && !isExpired(today) && !expiresOn.isAfter(today.plusDays(EXPIRY_WARNING_DAYS));
    }
}
