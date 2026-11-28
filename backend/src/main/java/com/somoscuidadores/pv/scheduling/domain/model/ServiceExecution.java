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
 * </ul>
 * Las horas programadas no cambian: la diferencia queda visible para revisar y, en la Fase 8, liquidar.
 */
public record ServiceExecution(UUID serviceId, UUID assignmentId, UUID workerId, Instant actualStart,
                               Instant actualEnd, ExecutionSource startSource, ExecutionSource endSource,
                               String note, long version) {

    public static final Duration EARLY_CHECK_IN = Duration.ofHours(1);
    public static final Duration MAX_DURATION = Duration.ofHours(24);
    /** Las horas que registra la oficina deben quedar razonablemente cerca del horario programado. */
    public static final Duration MAX_DEVIATION = Duration.ofHours(12);

    public ServiceExecution {
        Objects.requireNonNull(serviceId);
        Objects.requireNonNull(assignmentId);
        Objects.requireNonNull(workerId);
        Objects.requireNonNull(actualStart);
        Objects.requireNonNull(startSource);
    }

    public static ServiceExecution checkIn(CareService service, Assignment assignment, Instant now) {
        if (service.status() != ServiceStatus.ASIGNADO) {
            throw new ExecutionRuleException("fichaje-no-permitido", "Este servicio no está pendiente de realizar.");
        }
        Instant opens = service.schedule().start().minus(EARLY_CHECK_IN);
        if (now.isBefore(opens)) {
            throw new ExecutionRuleException("fichaje-demasiado-pronto",
                "Aún no puedes fichar la entrada: se abre una hora antes del inicio del servicio.");
        }
        if (!now.isBefore(service.schedule().end())) {
            throw new ExecutionRuleException("fichaje-fuera-de-plazo",
                "El servicio ya debería haber terminado. Avisa a la oficina para que registre las horas.");
        }
        return new ServiceExecution(service.id(), assignment.id(), assignment.workerId(), now, null,
            ExecutionSource.TRABAJADOR, null, null, 0);
    }

    public ServiceExecution checkOut(Instant now, String note) {
        if (actualEnd != null) {
            throw new ExecutionRuleException("salida-ya-fichada", "Ya fichaste la salida de este servicio.");
        }
        if (!now.isAfter(actualStart)) {
            throw new ExecutionRuleException("horas-invalidas", "La salida debe ser posterior a la entrada.");
        }
        if (Duration.between(actualStart, now).compareTo(MAX_DURATION) > 0) {
            throw new ExecutionRuleException("fichaje-fuera-de-plazo",
                "Han pasado más de 24 horas desde la entrada. Avisa a la oficina para que registre las horas.");
        }
        return new ServiceExecution(serviceId, assignmentId, workerId, actualStart, now, startSource,
            ExecutionSource.TRABAJADOR, Fields.optional(note, "La nota", 500), version);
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
        ExecutionSource startSource = current != null && current.actualStart().equals(start)
            ? current.startSource() : ExecutionSource.OFICINA;
        ExecutionSource endSource = current != null && end.equals(current.actualEnd())
            ? current.endSource() : ExecutionSource.OFICINA;
        String n = note == null && current != null ? current.note() : Fields.optional(note, "La nota", 500);
        return new ServiceExecution(service.id(), assignment.id(), assignment.workerId(), start, end, startSource,
            endSource, n, current == null ? 0 : current.version());
    }

    public boolean finished() {
        return actualEnd != null;
    }

    /** Minutos reales trabajados (nulo mientras está en curso). */
    public Long actualMinutes() {
        return actualEnd == null ? null : Duration.between(actualStart, actualEnd).toMinutes();
    }
}
