package com.somoscuidadores.pv.workers.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.workers.domain.exception.AbsenceTransitionException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Ausencia por días completos (fechas de Europe/Madrid, ambos extremos incluidos).
 * <pre>
 *   SOLICITADA ──aprobar──▶ APROBADA ──cancelar──▶ CANCELADA
 *       │ rechazar                ▲
 *       ▼                         └── registrada directamente por la oficina
 *   RECHAZADA        SOLICITADA ──cancelar──▶ CANCELADA
 * </pre>
 */
public record Absence(UUID id, UUID workerId, AbsenceType type, LocalDate startDate, LocalDate endDate,
                      AbsenceStatus status, String reason, UUID requestedBy, UUID decidedBy, Instant decidedAt,
                      Instant createdAt, long version) {

    public static final int MAX_DAYS = 366;

    public Absence {
        Objects.requireNonNull(id);
        Objects.requireNonNull(workerId);
        Objects.requireNonNull(type);
        Objects.requireNonNull(startDate);
        Objects.requireNonNull(endDate);
        Objects.requireNonNull(status);
    }

    /** Solicitud del propio trabajador: queda pendiente de aprobación y no puede empezar en el pasado. */
    public static Absence request(UUID workerId, AbsenceType type, LocalDate start, LocalDate end, String reason,
                                  UUID requestedBy, LocalDate today, Instant now) {
        validate(type, start, end);
        if (start.isBefore(today)) {
            throw new InvalidInputException("fecha-invalida", "No se puede solicitar una ausencia en fechas pasadas.");
        }
        return new Absence(UUID.randomUUID(), workerId, type, start, end, AbsenceStatus.SOLICITADA,
            Fields.optional(reason, "El motivo", 500), requestedBy, null, null, now, 0);
    }

    /** Registro por la oficina (p. ej. una baja médica comunicada): queda aprobada directamente. */
    public static Absence register(UUID workerId, AbsenceType type, LocalDate start, LocalDate end, String reason,
                                   UUID registeredBy, Instant now) {
        validate(type, start, end);
        return new Absence(UUID.randomUUID(), workerId, type, start, end, AbsenceStatus.APROBADA,
            Fields.optional(reason, "El motivo", 500), registeredBy, registeredBy, now, now, 0);
    }

    private static void validate(AbsenceType type, LocalDate start, LocalDate end) {
        if (type == null || start == null || end == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica el tipo y las fechas de la ausencia.");
        }
        if (end.isBefore(start)) {
            throw new InvalidInputException("fecha-invalida", "La fecha de fin no puede ser anterior a la de inicio.");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw new InvalidInputException("fecha-invalida", "Una ausencia no puede superar " + MAX_DAYS + " días.");
        }
    }

    public boolean blocksSchedule() {
        return status == AbsenceStatus.SOLICITADA || status == AbsenceStatus.APROBADA;
    }

    public long days() {
        return ChronoUnit.DAYS.between(startDate, endDate) + 1;
    }

    public Absence approve(UUID by, Instant now) {
        require(status == AbsenceStatus.SOLICITADA);
        return decided(AbsenceStatus.APROBADA, by, now);
    }

    public Absence reject(UUID by, Instant now) {
        require(status == AbsenceStatus.SOLICITADA);
        return decided(AbsenceStatus.RECHAZADA, by, now);
    }

    /** La oficina puede cancelar cualquier ausencia vigente. */
    public Absence cancel(UUID by, Instant now) {
        require(blocksSchedule());
        return decided(AbsenceStatus.CANCELADA, by, now);
    }

    /** El trabajador puede retirar una solicitud o una ausencia aprobada que aún no ha empezado. */
    public Absence cancelByWorker(UUID by, LocalDate today, Instant now) {
        require(status == AbsenceStatus.SOLICITADA || (status == AbsenceStatus.APROBADA && startDate.isAfter(today)));
        return decided(AbsenceStatus.CANCELADA, by, now);
    }

    private Absence decided(AbsenceStatus newStatus, UUID by, Instant now) {
        return new Absence(id, workerId, type, startDate, endDate, newStatus, reason, requestedBy, by, now,
            createdAt, version);
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new AbsenceTransitionException();
        }
    }
}
