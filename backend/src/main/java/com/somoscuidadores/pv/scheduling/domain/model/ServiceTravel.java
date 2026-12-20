package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.scheduling.domain.exception.ExecutionRuleException;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Desplazamiento del trabajador hasta el punto de recogida: desde «Iniciar desplazamiento» hasta «He llegado».
 * {@code *SyncedAt}: si el paso se hizo sin conexión, cuándo llegó al servidor (la hora es la del móvil).
 */
public record ServiceTravel(UUID serviceId, UUID assignmentId, UUID workerId, Instant startedAt, Instant startedSyncedAt,
                            Instant arrivedAt, Instant arrivedSyncedAt, long version) {

    /** Antelación máxima con la que se puede iniciar el desplazamiento respecto a la recogida. */
    public static final Duration EARLIEST_START = Duration.ofHours(3);

    public ServiceTravel {
        Objects.requireNonNull(serviceId);
        Objects.requireNonNull(startedAt);
    }

    public static ServiceTravel start(CareService service, Assignment assignment, Instant occurredAt, Instant now) {
        if (service.status() != ServiceStatus.ASIGNADO) {
            throw new ExecutionRuleException("desplazamiento-no-permitido", "Este servicio no está pendiente de realizar.");
        }
        Instant when = ServiceExecution.eventTime(occurredAt, now);
        if (when.isBefore(service.schedule().start().minus(EARLIEST_START))) {
            throw new ExecutionRuleException("desplazamiento-demasiado-pronto",
                "Aún es pronto: puedes iniciar el desplazamiento desde 3 horas antes de la recogida.");
        }
        return new ServiceTravel(service.id(), assignment.id(), assignment.workerId(), when,
            occurredAt == null ? null : now, null, null, 0);
    }

    public boolean arrived() {
        return arrivedAt != null;
    }

    public ServiceTravel arrive(Instant occurredAt, Instant now) {
        if (arrived()) {
            throw new ExecutionRuleException("llegada-ya-registrada", "Ya registraste la llegada a este servicio.");
        }
        Instant when = ServiceExecution.eventTime(occurredAt, now);
        if (when.isBefore(startedAt)) {
            throw new ExecutionRuleException("horas-invalidas", "La llegada no puede ser anterior al inicio del desplazamiento.");
        }
        return new ServiceTravel(serviceId, assignmentId, workerId, startedAt, startedSyncedAt, when,
            occurredAt == null ? null : now, version);
    }

    /** Minutos de desplazamiento (nulo hasta la llegada). */
    public Long travelMinutes() {
        return arrivedAt == null ? null : Duration.between(startedAt, arrivedAt).toMinutes();
    }
}
