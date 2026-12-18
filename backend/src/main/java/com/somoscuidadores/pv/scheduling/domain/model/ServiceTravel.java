package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.scheduling.domain.exception.ExecutionRuleException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Desplazamiento del trabajador hasta el punto de recogida: desde «Iniciar desplazamiento» hasta «He llegado».
 * {@code gpsKm} es un control calculado con {@link GpsTrack}; no es lo que se paga.
 * {@code *SyncedAt}: si el paso se hizo sin conexión, cuándo llegó al servidor (la hora es la del móvil).
 */
public record ServiceTravel(UUID serviceId, UUID assignmentId, UUID workerId, Instant startedAt, Instant startedSyncedAt,
                            Position start, Instant arrivedAt, Instant arrivedSyncedAt, Position arrival,
                            BigDecimal gpsKm, int gpsPoints, int gpsRejected, int gpsGaps, long version) {

    /** Antelación máxima con la que se puede iniciar el desplazamiento respecto a la recogida. */
    public static final Duration EARLIEST_START = Duration.ofHours(3);

    public record Position(double lat, double lng, double accuracyM) {
    }

    public ServiceTravel {
        Objects.requireNonNull(serviceId);
        Objects.requireNonNull(startedAt);
        gpsKm = gpsKm == null ? BigDecimal.ZERO : gpsKm.setScale(3, RoundingMode.HALF_UP);
    }

    public static ServiceTravel start(CareService service, Assignment assignment, Instant occurredAt, Instant now,
                                      Position at) {
        if (service.status() != ServiceStatus.ASIGNADO) {
            throw new ExecutionRuleException("desplazamiento-no-permitido", "Este servicio no está pendiente de realizar.");
        }
        Instant when = ServiceExecution.eventTime(occurredAt, now);
        if (when.isBefore(service.schedule().start().minus(EARLIEST_START))) {
            throw new ExecutionRuleException("desplazamiento-demasiado-pronto",
                "Aún es pronto: puedes iniciar el desplazamiento desde 3 horas antes de la recogida.");
        }
        return new ServiceTravel(service.id(), assignment.id(), assignment.workerId(), when,
            occurredAt == null ? null : now, at, null, null, null, BigDecimal.ZERO, 0, 0, 0, 0);
    }

    public boolean arrived() {
        return arrivedAt != null;
    }

    public ServiceTravel withGps(GpsTrack.Result r) {
        return new ServiceTravel(serviceId, assignmentId, workerId, startedAt, startedSyncedAt, start, arrivedAt,
            arrivedSyncedAt, arrival, gpsKm.add(BigDecimal.valueOf(r.addedKm())), gpsPoints + r.accepted().size(),
            gpsRejected + r.rejected(), gpsGaps + r.gaps(), version);
    }

    public ServiceTravel arrive(Instant occurredAt, Instant now, Position at) {
        if (arrived()) {
            throw new ExecutionRuleException("llegada-ya-registrada", "Ya registraste la llegada a este servicio.");
        }
        Instant when = ServiceExecution.eventTime(occurredAt, now);
        if (when.isBefore(startedAt)) {
            throw new ExecutionRuleException("horas-invalidas", "La llegada no puede ser anterior al inicio del desplazamiento.");
        }
        return new ServiceTravel(serviceId, assignmentId, workerId, startedAt, startedSyncedAt, start, when,
            occurredAt == null ? null : now, at, gpsKm, gpsPoints, gpsRejected, gpsGaps, version);
    }

    /** Minutos de desplazamiento (nulo hasta la llegada). */
    public Long travelMinutes() {
        return arrivedAt == null ? null : Duration.between(startedAt, arrivedAt).toMinutes();
    }
}
