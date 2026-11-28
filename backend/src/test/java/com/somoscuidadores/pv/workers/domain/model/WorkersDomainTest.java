package com.somoscuidadores.pv.workers.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.workers.domain.exception.AbsenceTransitionException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class WorkersDomainTest {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 26);
    static final Instant NOW = Instant.parse("2026-11-26T09:00:00Z");
    static final UUID WORKER = UUID.randomUUID();
    static final UUID USER = UUID.randomUUID();

    static AvailabilitySlot slot(DayOfWeek d, String from, String to) {
        return new AvailabilitySlot(d, LocalTime.parse(from), LocalTime.parse(to));
    }

    @Nested
    class Availability {

        @Test
        void sortsAndAcceptsContiguousSlots() {
            List<AvailabilitySlot> week = AvailabilitySlot.validateWeek(List.of(
                slot(DayOfWeek.TUESDAY, "09:00", "13:00"),
                slot(DayOfWeek.MONDAY, "15:00", "19:00"),
                slot(DayOfWeek.MONDAY, "09:00", "15:00")));
            assertThat(week).extracting(AvailabilitySlot::dayOfWeek, AvailabilitySlot::start).containsExactly(
                org.assertj.core.groups.Tuple.tuple(DayOfWeek.MONDAY, LocalTime.of(9, 0)),
                org.assertj.core.groups.Tuple.tuple(DayOfWeek.MONDAY, LocalTime.of(15, 0)),
                org.assertj.core.groups.Tuple.tuple(DayOfWeek.TUESDAY, LocalTime.of(9, 0)));
        }

        @Test
        void rejectsOverlapsAndInvertedRanges() {
            assertThatThrownBy(() -> AvailabilitySlot.validateWeek(List.of(
                slot(DayOfWeek.MONDAY, "09:00", "14:00"), slot(DayOfWeek.MONDAY, "13:00", "18:00"))))
                .isInstanceOf(InvalidInputException.class).hasMessageContaining("se solapan");
            assertThatThrownBy(() -> slot(DayOfWeek.MONDAY, "18:00", "09:00"))
                .hasMessageContaining("posterior");
        }
    }

    @Nested
    class Absences {

        @Test
        void workerRequestIsPendingAndCannotStartInThePast() {
            Absence a = Absence.request(WORKER, AbsenceType.VACACIONES, TODAY.plusDays(10), TODAY.plusDays(14),
                " playa ", USER, TODAY, NOW);
            assertThat(a.status()).isEqualTo(AbsenceStatus.SOLICITADA);
            assertThat(a.days()).isEqualTo(5);
            assertThat(a.reason()).isEqualTo("playa");
            assertThatThrownBy(() -> Absence.request(WORKER, AbsenceType.VACACIONES, TODAY.minusDays(1), TODAY,
                null, USER, TODAY, NOW)).hasMessageContaining("pasadas");
        }

        @Test
        void officeRegistrationIsApprovedAndMayBeRetroactive() {
            Absence a = Absence.register(WORKER, AbsenceType.BAJA_MEDICA, TODAY.minusDays(3), TODAY.plusDays(2),
                null, USER, NOW);
            assertThat(a.status()).isEqualTo(AbsenceStatus.APROBADA);
            assertThat(a.decidedBy()).isEqualTo(USER);
        }

        @Test
        void validatesRange() {
            assertThatThrownBy(() -> Absence.register(WORKER, AbsenceType.OTRA, TODAY, TODAY.minusDays(1), null,
                USER, NOW)).hasMessageContaining("anterior");
            assertThatThrownBy(() -> Absence.register(WORKER, AbsenceType.OTRA, TODAY, TODAY.plusDays(400), null,
                USER, NOW)).hasMessageContaining("366");
        }

        @Test
        void transitions() {
            Absence pending = Absence.request(WORKER, AbsenceType.ASUNTOS_PROPIOS, TODAY.plusDays(1),
                TODAY.plusDays(1), null, USER, TODAY, NOW);
            Absence approved = pending.approve(USER, NOW);
            assertThat(approved.status()).isEqualTo(AbsenceStatus.APROBADA);
            assertThatThrownBy(() -> approved.approve(USER, NOW)).isInstanceOf(AbsenceTransitionException.class);
            assertThatThrownBy(() -> approved.reject(USER, NOW)).isInstanceOf(AbsenceTransitionException.class);
            assertThat(pending.reject(USER, NOW).blocksSchedule()).isFalse();

            // El trabajador puede retirar una aprobada futura, pero no una que ya ha empezado
            assertThat(approved.cancelByWorker(USER, TODAY, NOW).status()).isEqualTo(AbsenceStatus.CANCELADA);
            Absence started = Absence.register(WORKER, AbsenceType.BAJA_MEDICA, TODAY, TODAY.plusDays(3), null,
                USER, NOW);
            assertThatThrownBy(() -> started.cancelByWorker(USER, TODAY, NOW))
                .isInstanceOf(AbsenceTransitionException.class);
            assertThat(started.cancel(USER, NOW).status()).isEqualTo(AbsenceStatus.CANCELADA); // la oficina sí
        }
    }

    @Nested
    class Qualifications {

        @Test
        void expiryFlags() {
            Qualification q = Qualification.create(WORKER, QualificationType.PRIMEROS_AUXILIOS, null,
                TODAY.minusYears(2), TODAY.plusDays(20), TODAY, NOW);
            assertThat(q.isExpired(TODAY)).isFalse();
            assertThat(q.expiresSoon(TODAY)).isTrue();
            assertThat(q.isExpired(TODAY.plusDays(21))).isTrue();
            assertThat(q.expiresSoon(TODAY.plusDays(21))).isFalse();
        }

        @Test
        void otherRequiresDescriptionAndDatesMustBeConsistent() {
            assertThatThrownBy(() -> Qualification.create(WORKER, QualificationType.OTRA, " ", null, null, TODAY, NOW))
                .hasMessageContaining("descripción");
            assertThatThrownBy(() -> Qualification.create(WORKER, QualificationType.TCAE, null, TODAY,
                TODAY.minusDays(1), TODAY, NOW)).hasMessageContaining("anterior");
            assertThatThrownBy(() -> Qualification.create(WORKER, QualificationType.TCAE, null, TODAY.plusDays(1),
                null, TODAY, NOW)).hasMessageContaining("futura");
        }
    }
}
