package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Reglas de conflicto de agenda (regla de negocio 2). Puro: recibe los datos y decide, sin base de datos.
 * <ul>
 *   <li><b>Servicio solapado</b> (bloquea): otro servicio activo del trabajador se solapa, contando un margen de
 *       desplazamiento entre direcciones distintas. Dos servicios en la misma dirección pueden ir seguidos.</li>
 *   <li><b>Ausencia</b> (bloquea): una ausencia solicitada o aprobada cubre algún día (Europe/Madrid) del servicio.</li>
 *   <li><b>Fuera de disponibilidad</b> (solo aviso): el servicio no cabe en ninguna franja habitual de ese día.</li>
 * </ul>
 * Todo se calcula sobre instantes, así que medianoche y cambios de hora no requieren casos especiales.
 */
public final class ScheduleConflicts {

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d/M");

    private ScheduleConflicts() {
    }

    /** Servicio ya asignado al trabajador. */
    public record BusySlot(UUID serviceId, Instant start, Instant end, String address, String label) {
    }

    public record AbsenceSpan(LocalDate startDate, LocalDate endDate, String typeLabel, boolean pending) {
    }

    public record WeeklySlot(DayOfWeek day, LocalTime start, LocalTime end) {
    }

    public enum Kind { SERVICIO_SOLAPADO, AUSENCIA, FUERA_DE_DISPONIBILIDAD }

    /** {@code blocking=false}: solo aviso, no impide asignar. */
    public record Conflict(Kind kind, boolean blocking, String message) {
    }

    public record Candidate(Instant start, Instant end, String address) {
    }

    public static List<Conflict> evaluate(Candidate c, List<BusySlot> busy, List<AbsenceSpan> absences,
                                          List<WeeklySlot> availability, Duration travelBuffer) {
        List<Conflict> out = new ArrayList<>();
        for (BusySlot b : busy) {
            Duration gap = sameAddress(c.address(), b.address()) ? Duration.ZERO : travelBuffer;
            boolean overlaps = c.start().isBefore(b.end().plus(gap)) && b.start().isBefore(c.end().plus(gap));
            if (overlaps) {
                String why = c.start().isBefore(b.end()) && b.start().isBefore(c.end())
                    ? "Tiene otro servicio"
                    : "No le da tiempo a desplazarse desde/hasta otro servicio";
                out.add(new Conflict(Kind.SERVICIO_SOLAPADO, true,
                    why + " de " + hour(b.start()) + " a " + hour(b.end()) + " (" + b.label() + ")."));
            }
        }
        LocalDate firstDay = c.start().atZone(BusinessTime.ZONE).toLocalDate();
        LocalDate lastDay = c.end().minusNanos(1).atZone(BusinessTime.ZONE).toLocalDate();
        for (AbsenceSpan a : absences) {
            if (!a.startDate().isAfter(lastDay) && !a.endDate().isBefore(firstDay)) {
                out.add(new Conflict(Kind.AUSENCIA, true, (a.pending() ? "Tiene solicitada una ausencia" : "Está de ausencia")
                    + " (" + a.typeLabel() + ") del " + a.startDate().format(DAY) + " al " + a.endDate().format(DAY) + "."));
            }
        }
        if (!availability.isEmpty() && !fitsAvailability(c, availability)) {
            out.add(new Conflict(Kind.FUERA_DE_DISPONIBILIDAD, false,
                "Está fuera de su disponibilidad habitual de ese día."));
        }
        return out;
    }

    public static boolean blocks(List<Conflict> conflicts) {
        return conflicts.stream().anyMatch(Conflict::blocking);
    }

    /** Cabe si está contenido en una franja del día de inicio (los servicios nocturnos no caben en ninguna franja). */
    static boolean fitsAvailability(Candidate c, List<WeeklySlot> availability) {
        ZonedDateTime s = c.start().atZone(BusinessTime.ZONE);
        ZonedDateTime e = c.end().atZone(BusinessTime.ZONE);
        if (!s.toLocalDate().equals(e.toLocalDate()) && !e.toLocalTime().equals(LocalTime.MIDNIGHT)) {
            return false;
        }
        LocalTime endTime = e.toLocalTime().equals(LocalTime.MIDNIGHT) ? LocalTime.MAX : e.toLocalTime();
        return availability.stream().anyMatch(w -> w.day() == s.getDayOfWeek()
            && !s.toLocalTime().isBefore(w.start()) && !endTime.isAfter(w.end().equals(LocalTime.MIDNIGHT) ? LocalTime.MAX : w.end()));
    }

    static boolean sameAddress(String a, String b) {
        return a != null && b != null && normalize(a).equals(normalize(b));
    }

    private static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]", "");
    }

    private static String hour(Instant i) {
        return i.atZone(BusinessTime.ZONE).format(HOUR);
    }
}
