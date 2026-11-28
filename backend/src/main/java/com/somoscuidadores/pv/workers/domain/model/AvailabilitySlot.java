package com.somoscuidadores.pv.workers.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Franja de disponibilidad semanal habitual, en hora local de Europe/Madrid. */
public record AvailabilitySlot(DayOfWeek dayOfWeek, LocalTime start, LocalTime end) {

    public static final int MAX_SLOTS = 28;

    public AvailabilitySlot {
        if (dayOfWeek == null || start == null || end == null) {
            throw invalid("Cada franja necesita día, hora de inicio y hora de fin.");
        }
        if (!end.isAfter(start)) {
            throw invalid("La hora de fin debe ser posterior a la de inicio (" + start + "–" + end + ").");
        }
    }

    /**
     * Valida una semana completa: sin franjas solapadas el mismo día (pueden ser contiguas).
     * Devuelve las franjas ordenadas por día y hora.
     */
    public static List<AvailabilitySlot> validateWeek(List<AvailabilitySlot> slots) {
        if (slots == null) {
            return List.of();
        }
        if (slots.size() > MAX_SLOTS) {
            throw invalid("Demasiadas franjas (máximo " + MAX_SLOTS + ").");
        }
        List<AvailabilitySlot> sorted = new ArrayList<>(slots);
        sorted.sort(Comparator.comparing(AvailabilitySlot::dayOfWeek).thenComparing(AvailabilitySlot::start));
        for (int i = 1; i < sorted.size(); i++) {
            AvailabilitySlot prev = sorted.get(i - 1);
            AvailabilitySlot cur = sorted.get(i);
            if (prev.dayOfWeek() == cur.dayOfWeek() && cur.start().isBefore(prev.end())) {
                throw invalid("Las franjas " + prev.start() + "–" + prev.end() + " y " + cur.start() + "–" + cur.end()
                    + " del mismo día se solapan.");
            }
        }
        return List.copyOf(sorted);
    }

    private static InvalidInputException invalid(String message) {
        return new InvalidInputException("disponibilidad-invalida", message);
    }
}
