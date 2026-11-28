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
public record ServiceSchedule(LocalDate date, LocalTime startTime, LocalTime endTime, Instant start, Instant end) {

    public static final Duration MAX_DURATION = Duration.ofHours(24);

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
        return new ServiceSchedule(date, startTime, endTime, start, end);
    }

    /** Reconstruye el horario a partir de los instantes guardados. */
    public static ServiceSchedule fromInstants(Instant start, Instant end) {
        ZonedDateTime s = start.atZone(BusinessTime.ZONE);
        ZonedDateTime e = end.atZone(BusinessTime.ZONE);
        return new ServiceSchedule(s.toLocalDate(), s.toLocalTime(), e.toLocalTime(), start, end);
    }

    public boolean overnight() {
        return !end.atZone(BusinessTime.ZONE).toLocalDate().equals(date);
    }

    public Duration duration() {
        return Duration.between(start, end);
    }
}
