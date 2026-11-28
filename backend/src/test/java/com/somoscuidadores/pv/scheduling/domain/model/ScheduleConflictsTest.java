package com.somoscuidadores.pv.scheduling.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.AbsenceSpan;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.BusySlot;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.Candidate;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.Conflict;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.Kind;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.WeeklySlot;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ScheduleConflictsTest {

    static final Duration BUFFER = Duration.ofMinutes(30);
    static final String HOME_A = "Calle Luna 5, 28004 Madrid";
    static final String HOME_B = "Calle Sol 9, 28012 Madrid";

    static Candidate cand(String date, String from, String to, String address) {
        ServiceSchedule s = ServiceSchedule.of(LocalDate.parse(date), LocalTime.parse(from), LocalTime.parse(to));
        return new Candidate(s.start(), s.end(), address);
    }

    static BusySlot busy(String date, String from, String to, String address) {
        ServiceSchedule s = ServiceSchedule.of(LocalDate.parse(date), LocalTime.parse(from), LocalTime.parse(to));
        return new BusySlot(UUID.randomUUID(), s.start(), s.end(), address, "Aseo, Dolores");
    }

    static List<Conflict> eval(Candidate c, List<BusySlot> b) {
        return ScheduleConflicts.evaluate(c, b, List.of(), List.of(), BUFFER);
    }

    @Test
    void overlappingServicesBlock() {
        List<Conflict> c = eval(cand("2026-12-01", "10:00", "12:00", HOME_A), List.of(busy("2026-12-01", "11:00", "13:00", HOME_B)));
        assertThat(c).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo(Kind.SERVICIO_SOLAPADO);
            assertThat(x.blocking()).isTrue();
            assertThat(x.message()).contains("Tiene otro servicio de 11:00 a 13:00");
        });
    }

    @Test
    void travelBufferAppliesBetweenDifferentAddressesButNotTheSameOne() {
        BusySlot morning = busy("2026-12-01", "09:00", "11:00", HOME_B);
        // Empieza 15 min después en otra casa: no le da tiempo
        assertThat(eval(cand("2026-12-01", "11:15", "12:00", HOME_A), List.of(morning)))
            .singleElement().satisfies(x -> assertThat(x.message()).contains("No le da tiempo a desplazarse"));
        // 30 min después: justo a tiempo
        assertThat(eval(cand("2026-12-01", "11:30", "12:00", HOME_A), List.of(morning))).isEmpty();
        // Misma dirección (aunque escrita distinto): puede ir seguido
        assertThat(eval(cand("2026-12-01", "11:00", "12:00", "calle sol 9, 28012 MADRID"), List.of(morning))).isEmpty();
    }

    @Test
    void realTravelTimeIsUsedPerDirectionWhenAvailable() {
        // De B a A se tarda 50 min; de A a B, 20 min (p. ej. calles de un solo sentido)
        ScheduleConflicts.TravelTime travel = (from, to) -> from.equals(HOME_B) ? Duration.ofMinutes(50)
            : Duration.ofMinutes(20);
        BusySlot morningAtB = busy("2026-12-01", "09:00", "11:00", HOME_B);
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "11:40", "12:30", HOME_A), List.of(morningAtB),
            List.of(), List.of(), travel)).singleElement().satisfies(x -> assertThat(x.message())
                .contains("No le da tiempo a desplazarse desde otro servicio", "necesita 50 min de trayecto"));
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "11:50", "12:30", HOME_A), List.of(morningAtB),
            List.of(), List.of(), travel)).isEmpty();
        // El candidato va antes: se mira el trayecto de A hacia B (20 min)
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "08:00", "08:45", HOME_A), List.of(morningAtB),
            List.of(), List.of(), travel)).singleElement()
            .satisfies(x -> assertThat(x.message()).contains("hasta otro servicio", "20 min"));
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "08:00", "08:40", HOME_A), List.of(morningAtB),
            List.of(), List.of(), travel)).isEmpty();
    }

    @Test
    void nightServiceConflictsWithEarlyMorningServiceNextDay() {
        BusySlot night = busy("2026-12-01", "22:00", "08:00", HOME_B); // termina el 2 a las 08:00
        assertThat(eval(cand("2026-12-02", "07:00", "09:00", HOME_A), List.of(night))).hasSize(1);
        assertThat(eval(cand("2026-12-02", "08:30", "10:00", HOME_A), List.of(night))).isEmpty();
    }

    @Test
    void daylightSavingNightIsComparedOnRealInstants() {
        // Noche del 30 al 31 de octubre de 2027: 11 h reales (de 22:00 CEST a 08:00 CET)
        BusySlot night = busy("2027-10-30", "22:00", "08:00", HOME_B);
        assertThat(eval(cand("2027-10-31", "02:30", "03:00", HOME_B), List.of(night))).hasSize(1); // hora repetida
        assertThat(eval(cand("2027-10-31", "08:00", "09:00", HOME_B), List.of(night))).isEmpty();
    }

    @Test
    void absencesBlockByMadridDaysIncludingNightsThatCrossIntoThem() {
        List<AbsenceSpan> vacation = List.of(new AbsenceSpan(LocalDate.parse("2026-12-02"), LocalDate.parse("2026-12-05"),
            "vacaciones", false));
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "22:00", "08:00", HOME_A), List.of(), vacation,
            List.of(), BUFFER)).singleElement().satisfies(x -> {
                assertThat(x.kind()).isEqualTo(Kind.AUSENCIA);
                assertThat(x.message()).contains("Está de ausencia (vacaciones) del 2/12 al 5/12");
            });
        // Termina justo a medianoche del día 2: no toca la ausencia
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "20:00", "00:00", HOME_A), List.of(), vacation,
            List.of(), BUFFER)).isEmpty();
        List<AbsenceSpan> requested = List.of(new AbsenceSpan(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-01"),
            "asuntos propios", true));
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "10:00", "11:00", HOME_A), List.of(), requested,
            List.of(), BUFFER)).singleElement().satisfies(x -> assertThat(x.message()).startsWith("Tiene solicitada"));
    }

    @Test
    void outsideAvailabilityIsOnlyAWarning() {
        List<WeeklySlot> tuesdayMornings = List.of(new WeeklySlot(DayOfWeek.TUESDAY, LocalTime.of(8, 0), LocalTime.of(14, 0)));
        // 1-dic-2026 es martes
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "09:00", "11:00", HOME_A), List.of(), List.of(),
            tuesdayMornings, BUFFER)).isEmpty();
        List<Conflict> afternoon = ScheduleConflicts.evaluate(cand("2026-12-01", "16:00", "18:00", HOME_A), List.of(),
            List.of(), tuesdayMornings, BUFFER);
        assertThat(afternoon).singleElement().satisfies(x -> {
            assertThat(x.kind()).isEqualTo(Kind.FUERA_DE_DISPONIBILIDAD);
            assertThat(x.blocking()).isFalse();
        });
        assertThat(ScheduleConflicts.blocks(afternoon)).isFalse();
        // Sin disponibilidad registrada no hay aviso
        assertThat(ScheduleConflicts.evaluate(cand("2026-12-01", "16:00", "18:00", HOME_A), List.of(), List.of(),
            List.of(), BUFFER)).isEmpty();
    }
}
