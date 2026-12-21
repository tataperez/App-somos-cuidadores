package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Periodo de asistencia hospitalaria: un trabajador acompaña a un paciente cada día, en el mismo turno, desde el
 * inicio hasta el fin previsto. Cada día es un servicio normal (horas reales, facturación y liquidación). El fin
 * previsto se puede prorrogar o adelantar; nunca se da por terminado solo: lo confirma la oficina.
 */
public record CarePeriod(UUID id, UUID careRecipientId, UUID clientId, UUID serviceTypeId, UUID workerId,
                         LocalDate startDate, LocalDate expectedEndDate, LocalDate actualEndDate, LocalTime shiftStart,
                         LocalTime shiftEnd, String place, String notes, CarePeriodStatus status, UUID createdBy,
                         Instant createdAt, long version) {

    /** Días como máximo de un periodo (se puede prorrogar las veces que haga falta dentro de este límite). */
    public static final int MAX_DAYS = 366;

    public static CarePeriod create(UUID recipientId, UUID clientId, UUID typeId, UUID workerId, LocalDate start,
                                    LocalDate expectedEnd, LocalTime shiftStart, LocalTime shiftEnd, String place,
                                    String notes, LocalDate today, UUID createdBy, Instant now) {
        if (start == null || expectedEnd == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica el día de inicio y el fin previsto.");
        }
        if (start.isBefore(today)) {
            throw new InvalidInputException("inicio-pasado", "El periodo no puede empezar en un día que ya ha pasado.");
        }
        if (shiftStart == null || shiftEnd == null || shiftStart.equals(shiftEnd)) {
            throw new InvalidInputException("turno-invalido", "Indica la hora de inicio y de fin del turno (distintas).");
        }
        CarePeriod p = new CarePeriod(UUID.randomUUID(), recipientId, clientId, typeId, workerId, start, expectedEnd,
            null, shiftStart, shiftEnd, Fields.required(place, "El lugar", 420), Fields.optional(notes, "Las notas", 2000),
            CarePeriodStatus.ACTIVO, createdBy, now, 0);
        p.checkLength(expectedEnd);
        return p;
    }

    public boolean active() {
        return status == CarePeriodStatus.ACTIVO;
    }

    /** Nueva fecha de fin prevista (prórroga si es posterior, adelanto si es anterior). */
    public CarePeriod withExpectedEnd(LocalDate newEnd, LocalDate today) {
        requireActive();
        if (newEnd == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica la nueva fecha de fin prevista.");
        }
        if (newEnd.equals(expectedEndDate)) {
            throw new InvalidInputException("fecha-igual", "La fecha de fin prevista ya es esa.");
        }
        if (newEnd.isBefore(today.minusDays(1))) {
            throw new InvalidInputException("fin-pasado", "La nueva fecha de fin no puede ser anterior a ayer.");
        }
        checkLength(newEnd);
        return new CarePeriod(id, careRecipientId, clientId, serviceTypeId, workerId, startDate, newEnd, null,
            shiftStart, shiftEnd, place, notes, status, createdBy, createdAt, version);
    }

    /** Confirma el fin: {@code lastDay} es el último día con asistencia (los días posteriores se cancelan). */
    public CarePeriod finish(LocalDate lastDay) {
        requireActive();
        if (lastDay == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica el último día de asistencia.");
        }
        if (lastDay.isBefore(startDate.minusDays(1))) {
            throw new InvalidInputException("fin-invalido", "El último día no puede ser anterior al inicio del periodo.");
        }
        return new CarePeriod(id, careRecipientId, clientId, serviceTypeId, workerId, startDate, expectedEndDate,
            lastDay, shiftStart, shiftEnd, place, notes, CarePeriodStatus.FINALIZADO, createdBy, createdAt, version);
    }

    public CarePeriod withWorker(UUID worker) {
        requireActive();
        return new CarePeriod(id, careRecipientId, clientId, serviceTypeId, worker, startDate, expectedEndDate,
            actualEndDate, shiftStart, shiftEnd, place, notes, status, createdBy, createdAt, version);
    }

    public void requireActive() {
        if (!active()) {
            throw new BusinessRuleException("periodo-finalizado", "El periodo ya está finalizado.");
        }
    }

    private void checkLength(LocalDate end) {
        if (end.isBefore(startDate)) {
            throw new InvalidInputException("fin-invalido", "El fin previsto no puede ser anterior al inicio.");
        }
        if (ChronoUnit.DAYS.between(startDate, end) + 1 > MAX_DAYS) {
            throw new InvalidInputException("periodo-largo", "Un periodo no puede pasar de " + MAX_DAYS + " días.");
        }
    }
}
