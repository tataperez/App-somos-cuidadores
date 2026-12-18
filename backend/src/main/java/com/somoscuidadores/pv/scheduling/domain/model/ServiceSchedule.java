package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/**
 * Horario de un servicio tal como lo entiende la oficina: un día y unas horas de reloj en Europe/Madrid.
 * Si la hora de fin es anterior o igual a la de inicio, el servicio termina al día siguiente (p. ej. noche
 * 22:00–08:00). Los instantes se calculan con las reglas de la zona, así que los cambios de hora (último domingo
 * de marzo y de octubre) dan la duración real: una noche de 22:00 a 08:00 dura 9 h en marzo y 11 h en octubre.
 */
public record ServiceSchedule(LocalDate date, LocalTime startTime, LocalTime endTime, Instant start, Instant end,
                              boolean endOpen) {

    public static final Duration MAX_DURATION = Duration.ofHours(24);
    /** Fin abierto: duración estimada por defecto y límites (solo para planificar, nunca para cobrar). */
    public static final Duration DEFAULT_ESTIMATE = Duration.ofHours(2);
    public static final Duration MIN_ESTIMATE = Duration.ofMinutes(15);
    public static final Duration MAX_ESTIMATE = Duration.ofHours(12);

    public static ServiceSchedule of(LocalDate date, LocalTime startTime, LocalTime endTime) {
        if (date == null || startTime == null || endTime == null) {
            throw new InvalidInputException("horario-invalido", "Indica el día y las horas de inicio y fin.");
        }
        if (startTime.equals(endTime)) {
            throw new InvalidInputException("horario-invalido", "La hora de fin no puede ser igual a la de inicio.");
        }
        LocalDate endDate = endTime.isAfter(startTime) ? date : date.plusDays(1);
        // ZonedDateTime.of resuelve los huecos del cambio de hora avanzando y los solapes con el primer desfase
        Instant start = ZonedDateTime.of(date, startTime, BusinessTime.ZONE).toInstant();
        Instant end = ZonedDateTime.of(endDate, endTime, BusinessTime.ZONE).toInstant();
        if (!end.isAfter(start) || Duration.between(start, end).compareTo(MAX_DURATION) > 0) {
            throw new InvalidInputException("horario-invalido", "Un servicio no puede durar más de 24 horas.");
        }
        return new ServiceSchedule(date, startTime, endTime, start, end, false);
    }

    /**
     * Servicio sin hora de fin conocida: solo la hora de recogida. Para planificar (solapes, 30 min de trayecto,
     * avisos de «se está alargando») se reserva una duración estimada; no es una hora de fin ni se cobra por ella.
     */
    public static ServiceSchedule openEnded(LocalDate date, LocalTime startTime, Duration estimate) {
        if (date == null || startTime == null) {
            throw new InvalidInputException("horario-invalido", "Indica el día y la hora de recogida.");
        }
        Duration e = estimate == null ? DEFAULT_ESTIMATE : estimate;
        if (e.compareTo(MIN_ESTIMATE) < 0 || e.compareTo(MAX_ESTIMATE) > 0) {
            throw new InvalidInputException("horario-invalido",
                "La duración estimada debe estar entre 15 minutos y 12 horas.");
        }
        Instant start = ZonedDateTime.of(date, startTime, BusinessTime.ZONE).toInstant();
        Instant end = start.plus(e);
        return new ServiceSchedule(date, startTime, end.atZone(BusinessTime.ZONE).toLocalTime(), start, end, true);
    }

    /** Reconstruye el horario a partir de los instantes guardados. */
    public static ServiceSchedule fromInstants(Instant start, Instant end) {
        return fromInstants(start, end, false);
    }

    public static ServiceSchedule fromInstants(Instant start, Instant end, boolean endOpen) {
        ZonedDateTime s = start.atZone(BusinessTime.ZONE);
        ZonedDateTime e = end.atZone(BusinessTime.ZONE);
        return new ServiceSchedule(s.toLocalDate(), s.toLocalTime(), e.toLocalTime(), start, end, endOpen);
    }

    public boolean overnight() {
        return !end.atZone(BusinessTime.ZONE).toLocalDate().equals(date);
    }

    public Duration duration() {
        return Duration.between(start, end);
    }
}
