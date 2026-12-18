package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.scheduling.domain.exception.ExecutionRuleException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Horas reales de un servicio (regla de negocio 5: programadas y reales por separado).
 * <ul>
 *   <li>El trabajador ficha la <b>entrada</b> desde {@link #EARLY_CHECK_IN} antes del inicio programado hasta el fin
 *       programado, y la <b>salida</b> cuando termina; al fichar la salida el servicio queda REALIZADO.</li>
 *   <li>La oficina puede registrar o corregir las horas (si alguien olvidó fichar), siempre con motivo y auditado.</li>
 *   <li>Sin conexión, el móvil guarda la hora en que se pulsó y la envía al recuperarla: se acepta si no está en el
 *       futuro ni tiene más de {@link #OFFLINE_WINDOW}, y queda constancia de cuándo llegó ({@code *SyncedAt}).
 *       En línea, la hora es siempre la del servidor.</li>
 * </ul>
 * Las horas programadas no cambian: la diferencia queda visible para revisar y, en la Fase 8, liquidar.
 */
public record ServiceExecution(UUID serviceId, UUID assignmentId, UUID workerId, Instant actualStart,
                               Instant actualEnd, ExecutionSource startSource, ExecutionSource endSource,
                               String note, Instant startSyncedAt, Instant endSyncedAt, long version) {

    public static final Duration EARLY_CHECK_IN = Duration.ofHours(1);
    public static final Duration MAX_DURATION = Duration.ofHours(24);
    /** Las horas que registra la oficina deben quedar razonablemente cerca del horario programado. */
    public static final Duration MAX_DEVIATION = Duration.ofHours(12);
    /** Un fichaje guardado sin conexión se acepta hasta este plazo después; si no, lo registra la oficina. */
    public static final Duration OFFLINE_WINDOW = Duration.ofHours(48);
    /** Margen para relojes de móvil algo adelantados. */
    public static final Duration CLOCK_SKEW = Duration.ofMinutes(2);

    public ServiceExecution {
        Objects.requireNonNull(serviceId);
        Objects.requireNonNull(assignmentId);
        Objects.requireNonNull(workerId);
        Objects.requireNonNull(actualStart);
        Objects.requireNonNull(startSource);
    }

    /**
     * Momento del fichaje: el del servidor ({@code now}) o, si viene de la cola sin conexión, el que guardó el móvil,
     * siempre que no esté en el futuro ni sea demasiado antiguo.
     */
    public static Instant eventTime(Instant occurredAt, Instant now) {
        if (occurredAt == null) {
            return now;
        }
        if (occurredAt.isAfter(now.plus(CLOCK_SKEW))) {
            throw new ExecutionRuleException("hora-en-futuro",
                "La hora del fichaje está en el futuro. Revisa la fecha y la hora del móvil.");
        }
        if (occurredAt.isBefore(now.minus(OFFLINE_WINDOW))) {
            throw new ExecutionRuleException("fichaje-sin-conexion-caducado",
                "Este fichaje sin conexión tiene más de 48 horas. Avisa a la oficina para que registre las horas.");
        }
        return occurredAt.isAfter(now) ? now : occurredAt;
    }

    /** @param occurredAt hora guardada en el móvil sin conexión, o {@code null} si el fichaje es en línea */
    public static ServiceExecution checkIn(CareService service, Assignment assignment, Instant occurredAt, Instant now) {
        Instant at = eventTime(occurredAt, now);
        if (service.status() != ServiceStatus.ASIGNADO) {
            throw new ExecutionRuleException("fichaje-no-permitido", "Este servicio no está pendiente de realizar.");
        }
        Instant opens = service.schedule().start().minus(EARLY_CHECK_IN);
        if (at.isBefore(opens)) {
            throw new ExecutionRuleException("fichaje-demasiado-pronto",
                "Aún no puedes fichar la entrada: se abre una hora antes del inicio del servicio.");
        }
        Instant closes = service.schedule().endOpen()
            ? service.schedule().start().plus(ServiceSchedule.MAX_ESTIMATE) : service.schedule().end();
        if (!at.isBefore(closes)) {
            throw new ExecutionRuleException("fichaje-fuera-de-plazo",
                "El servicio ya debería haber terminado. Avisa a la oficina para que registre las horas.");
        }
        return new ServiceExecution(service.id(), assignment.id(), assignment.workerId(), at, null,
            ExecutionSource.TRABAJADOR, null, null, occurredAt == null ? null : now, null, 0);
    }

    /** @param occurredAt hora guardada en el móvil sin conexión, o {@code null} si el fichaje es en línea */
    public ServiceExecution checkOut(Instant occurredAt, Instant now, String note) {
        Instant at = eventTime(occurredAt, now);
        if (actualEnd != null) {
            throw new ExecutionRuleException("salida-ya-fichada", "Ya fichaste la salida de este servicio.");
        }
        if (!at.isAfter(actualStart)) {
            throw new ExecutionRuleException("horas-invalidas", "La salida debe ser posterior a la entrada.");
        }
        if (Duration.between(actualStart, at).compareTo(MAX_DURATION) > 0) {
            throw new ExecutionRuleException("fichaje-fuera-de-plazo",
                "Han pasado más de 24 horas desde la entrada. Avisa a la oficina para que registre las horas.");
        }
        return new ServiceExecution(serviceId, assignmentId, workerId, actualStart, at, startSource,
            ExecutionSource.TRABAJADOR, Fields.optional(note, "La nota", 500), startSyncedAt,
            occurredAt == null ? null : now, version);
    }

    /** Registro o corrección de la oficina: entrada y salida completas, ya pasadas y cerca del horario programado. */
    public static ServiceExecution byOffice(CareService service, Assignment assignment, ServiceExecution current,
                                            Instant start, Instant end, String note, Instant now) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new ExecutionRuleException("horas-invalidas", "La hora de salida debe ser posterior a la de entrada.");
        }
        if (Duration.between(start, end).compareTo(MAX_DURATION) > 0) {
            throw new ExecutionRuleException("horas-invalidas", "Un servicio no puede durar más de 24 horas.");
        }
        if (end.isAfter(now)) {
            throw new ExecutionRuleException("horas-en-futuro", "No se pueden registrar horas que aún no han pasado.");
        }
        Instant earliest = service.schedule().start().minus(MAX_DEVIATION);
        Instant latest = service.schedule().end().plus(MAX_DEVIATION);
        if (start.isBefore(earliest) || end.isAfter(latest)) {
            throw new ExecutionRuleException("horas-lejos-del-horario",
                "Las horas reales están a más de 12 horas del horario programado. Revisa el día.");
        }
        // Cada hora conserva su origen si no cambia; si la oficina la cambia, pasa a ser de la oficina
        boolean keepsStart = current != null && current.actualStart().equals(start);
        boolean keepsEnd = current != null && end.equals(current.actualEnd());
        ExecutionSource startSource = keepsStart ? current.startSource() : ExecutionSource.OFICINA;
        ExecutionSource endSource = keepsEnd ? current.endSource() : ExecutionSource.OFICINA;
        String n = note == null && current != null ? current.note() : Fields.optional(note, "La nota", 500);
        return new ServiceExecution(service.id(), assignment.id(), assignment.workerId(), start, end, startSource,
            endSource, n, keepsStart ? current.startSyncedAt() : null, keepsEnd ? current.endSyncedAt() : null,
            current == null ? 0 : current.version());
    }

    public boolean finished() {
        return actualEnd != null;
    }

    /** Minutos reales trabajados (nulo mientras está en curso). */
    public Long actualMinutes() {
        return actualEnd == null ? null : Duration.between(actualStart, actualEnd).toMinutes();
    }
}
