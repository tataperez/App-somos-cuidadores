package com.somoscuidadores.pv.scheduling.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.scheduling.domain.exception.OfferNotAvailableException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceStateException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class SchedulingDomainTest {

    static final Instant NOW = Instant.parse("2026-11-27T09:00:00Z");
    static final UUID ID = UUID.randomUUID();

    static ServiceSchedule sch(String date, String from, String to) {
        return ServiceSchedule.of(LocalDate.parse(date), LocalTime.parse(from), LocalTime.parse(to));
    }

    @Nested
    class Schedule {

        @Test
        void daytimeServiceUsesMadridOffset() {
            ServiceSchedule winter = sch("2026-12-01", "09:00", "13:00");
            assertThat(winter.start()).isEqualTo(Instant.parse("2026-12-01T08:00:00Z")); // CET = UTC+1
            ServiceSchedule summer = sch("2027-07-01", "09:00", "13:00");
            assertThat(summer.start()).isEqualTo(Instant.parse("2027-07-01T07:00:00Z")); // CEST = UTC+2
            assertThat(winter.duration()).isEqualTo(Duration.ofHours(4));
            assertThat(winter.overnight()).isFalse();
        }

        @Test
        void overnightEndsNextDay() {
            ServiceSchedule night = sch("2026-12-01", "22:00", "08:00");
            assertThat(night.overnight()).isTrue();
            assertThat(night.duration()).isEqualTo(Duration.ofHours(10));
            assertThat(night.end()).isEqualTo(Instant.parse("2026-12-02T07:00:00Z"));
        }

        @Test
        void daylightSavingChangesTheRealDurationOfANight() {
            // Último domingo de marzo de 2027 (28): a las 02:00 pasan a ser las 03:00
            assertThat(sch("2027-03-27", "22:00", "08:00").duration()).isEqualTo(Duration.ofHours(9));
            // Último domingo de octubre de 2027 (31): a las 03:00 vuelven a ser las 02:00
            assertThat(sch("2027-10-30", "22:00", "08:00").duration()).isEqualTo(Duration.ofHours(11));
        }

        @Test
        void roundTripFromInstants() {
            ServiceSchedule night = sch("2027-10-30", "22:00", "08:00");
            ServiceSchedule back = ServiceSchedule.fromInstants(night.start(), night.end());
            assertThat(back.date()).isEqualTo(night.date());
            assertThat(back.startTime()).isEqualTo(LocalTime.of(22, 0));
            assertThat(back.endTime()).isEqualTo(LocalTime.of(8, 0));
        }

        @Test
        void rejectsEqualTimesAndMissingData() {
            assertThatThrownBy(() -> sch("2026-12-01", "09:00", "09:00")).isInstanceOf(InvalidInputException.class);
            assertThatThrownBy(() -> ServiceSchedule.of(null, LocalTime.NOON, LocalTime.MIDNIGHT))
                .isInstanceOf(InvalidInputException.class);
        }
    }

    @Nested
    class Services {

        CareService pending() {
            return CareService.create(ID, ID, ID, sch("2026-12-01", "09:00", "13:00"), "Calle Mayor 1", null, ID, NOW);
        }

        @Test
        void mustStartInTheFuture() {
            assertThatThrownBy(() -> CareService.create(ID, ID, ID, sch("2026-11-01", "09:00", "10:00"), "x", null,
                ID, NOW)).hasMessageContaining("futuro");
        }

        @Test
        void transitions() {
            CareService offered = pending().offered();
            assertThat(offered.status()).isEqualTo(ServiceStatus.OFERTADO);
            assertThat(offered.offered().status()).isEqualTo(ServiceStatus.OFERTADO); // se pueden añadir propuestas
            CareService assigned = offered.assigned();
            assertThat(assigned.status()).isEqualTo(ServiceStatus.ASIGNADO);
            assertThatThrownBy(assigned::offered).isInstanceOf(ServiceStateException.class);
            assertThatThrownBy(assigned::assigned).isInstanceOf(ServiceStateException.class);
            assertThat(assigned.unassigned().status()).isEqualTo(ServiceStatus.PENDIENTE);
            assertThat(offered.noOpenProposals().status()).isEqualTo(ServiceStatus.PENDIENTE);
        }

        @Test
        void cancellationKeepsDataRequiresReasonAndIsFinal() {
            assertThatThrownBy(() -> pending().cancel(" ", NOW)).hasMessageContaining("motivo");
            CareService cancelled = pending().cancel("La familia lo anula", NOW);
            assertThat(cancelled.status()).isEqualTo(ServiceStatus.CANCELADO);
            assertThat(cancelled.address()).isEqualTo("Calle Mayor 1");
            assertThatThrownBy(() -> cancelled.cancel("otra vez", NOW)).isInstanceOf(ServiceStateException.class);
            assertThatThrownBy(cancelled::assigned).isInstanceOf(ServiceStateException.class);
            assertThatThrownBy(() -> cancelled.reschedule(ID, sch("2026-12-02", "09:00", "10:00"), null, NOW))
                .isInstanceOf(ServiceStateException.class);
        }

        @Test
        void editingInstructionsOfAStartedServiceIsAllowedButMovingItToThePastIsNot() {
            CareService s = pending();
            Instant afterStart = s.schedule().start().plusSeconds(60);
            assertThat(s.reschedule(ID, s.schedule(), "Traer la medicación", afterStart).instructions())
                .isEqualTo("Traer la medicación");
            assertThatThrownBy(() -> s.reschedule(ID, sch("2026-11-01", "09:00", "10:00"), null, NOW))
                .hasMessageContaining("futuro");
        }
    }

    @Nested
    class Assignments {

        @Test
        void proposalCanBeAcceptedOrRejectedOnlyOnce() {
            Assignment p = Assignment.proposal(ID, ID, ID, NOW);
            Assignment accepted = p.accept(" encantada ", NOW);
            assertThat(accepted.status()).isEqualTo(AssignmentStatus.ACTIVA);
            assertThat(accepted.responseNote()).isEqualTo("encantada");
            assertThatThrownBy(() -> accepted.accept(null, NOW)).isInstanceOf(OfferNotAvailableException.class);
            assertThatThrownBy(() -> accepted.reject(null, NOW)).isInstanceOf(OfferNotAvailableException.class);
            assertThat(p.reject("no puedo", NOW).status()).isEqualTo(AssignmentStatus.RECHAZADA);
            assertThat(p.withdraw(NOW).isOpen()).isFalse();
            assertThat(Assignment.direct(ID, ID, ID, NOW).status()).isEqualTo(AssignmentStatus.ACTIVA);
        }
    }

    @Test
    void serviceTypeCodeIsDerivedFromName() {
        assertThat(ServiceType.create("  Paseo por el parque  ", null).code()).isEqualTo("PASEO_POR_EL_PARQUE");
        assertThat(ServiceType.create("Acompañamiento médico", null).code()).isEqualTo("ACOMPANAMIENTO_MEDICO");
        assertThatThrownBy(() -> ServiceType.create("¡!", null)).isInstanceOf(InvalidInputException.class);
    }

    @org.junit.jupiter.api.Test
    void anOpenEndedScheduleOnlyNeedsThePickupTimeAndReservesAnEstimateForPlanning() {
        ServiceSchedule open = ServiceSchedule.openEnded(LocalDate.parse("2026-12-21"), LocalTime.of(10, 0), null);
        assertThat(open.endOpen()).isTrue();
        assertThat(open.duration()).isEqualTo(java.time.Duration.ofHours(2)); // estimación por defecto
        ServiceSchedule longOne = ServiceSchedule.openEnded(LocalDate.parse("2026-12-21"), LocalTime.of(22, 0),
            java.time.Duration.ofHours(10));
        assertThat(longOne.overnight()).isTrue();
        assertThat(ServiceSchedule.fromInstants(longOne.start(), longOne.end(), true).endOpen()).isTrue();
        assertThat(ServiceSchedule.of(LocalDate.parse("2026-12-21"), LocalTime.of(10, 0), LocalTime.NOON).endOpen()).isFalse();
        assertThatThrownBy(() -> ServiceSchedule.openEnded(LocalDate.parse("2026-12-21"), LocalTime.NOON,
            java.time.Duration.ofMinutes(5))).hasMessageContaining("15 minutos");
        assertThatThrownBy(() -> ServiceSchedule.openEnded(null, LocalTime.NOON, null))
            .hasMessageContaining("hora de recogida");
    }
}
