package com.somoscuidadores.pv.scheduling.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.scheduling.domain.exception.ExecutionRuleException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServiceExecutionTest {

    // 1-dic-2026 de 10:00 a 12:00 en Madrid = 09:00–11:00 UTC
    static final ServiceSchedule SCHEDULE = ServiceSchedule.of(LocalDate.parse("2026-12-01"), LocalTime.of(10, 0),
        LocalTime.of(12, 0));

    static CareService service(ServiceStatus status) {
        return new CareService(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), SCHEDULE,
            "Calle Luna 5", null, status, null, null, null, Instant.parse("2026-11-01T00:00:00Z"), 0);
    }

    static Assignment assignment(CareService s) {
        return Assignment.direct(s.id(), UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-11-01T00:00:00Z"));
    }

    static Instant utc(String hhmm) {
        return Instant.parse("2026-12-01T" + hhmm + ":00Z");
    }

    @Test
    void checkInOpensOneHourBeforeAndClosesAtTheScheduledEnd() {
        CareService s = service(ServiceStatus.ASIGNADO);
        Assignment a = assignment(s);
        assertThatThrownBy(() -> ServiceExecution.checkIn(s, a, utc("07:59")))
            .isInstanceOf(ExecutionRuleException.class).hasMessageContaining("una hora antes");
        ServiceExecution e = ServiceExecution.checkIn(s, a, utc("08:00"));
        assertThat(e.actualStart()).isEqualTo(utc("08:00"));
        assertThat(e.startSource()).isEqualTo(ExecutionSource.TRABAJADOR);
        assertThat(e.finished()).isFalse();
        assertThat(e.actualMinutes()).isNull();
        assertThatThrownBy(() -> ServiceExecution.checkIn(s, a, utc("11:00")))
            .isInstanceOf(ExecutionRuleException.class).hasMessageContaining("Avisa a la oficina");
        assertThatThrownBy(() -> ServiceExecution.checkIn(service(ServiceStatus.CANCELADO), a, utc("09:00")))
            .isInstanceOf(ExecutionRuleException.class);
    }

    @Test
    void checkOutOnceAfterTheCheckIn() {
        CareService s = service(ServiceStatus.ASIGNADO);
        ServiceExecution in = ServiceExecution.checkIn(s, assignment(s), utc("09:05"));
        assertThatThrownBy(() -> in.checkOut(utc("09:05"), null)).isInstanceOf(ExecutionRuleException.class);
        ServiceExecution out = in.checkOut(utc("11:17"), "  Todo bien  ");
        assertThat(out.actualMinutes()).isEqualTo(132);
        assertThat(out.endSource()).isEqualTo(ExecutionSource.TRABAJADOR);
        assertThat(out.note()).isEqualTo("Todo bien");
        assertThatThrownBy(() -> out.checkOut(utc("11:30"), null))
            .isInstanceOf(ExecutionRuleException.class).hasMessageContaining("Ya fichaste la salida");
        assertThatThrownBy(() -> in.checkOut(utc("09:05").plusSeconds(24 * 3600 + 60), null))
            .isInstanceOf(ExecutionRuleException.class).hasMessageContaining("24 horas");
    }

    @Test
    void officeRecordsPastHoursCloseToTheScheduleAndKeepsTheWorkersUnchangedTimes() {
        CareService s = service(ServiceStatus.ASIGNADO);
        Assignment a = assignment(s);
        Instant now = utc("15:00");
        ServiceExecution fresh = ServiceExecution.byOffice(s, a, null, utc("09:00"), utc("11:00"), null, now);
        assertThat(fresh.startSource()).isEqualTo(ExecutionSource.OFICINA);
        assertThat(fresh.endSource()).isEqualTo(ExecutionSource.OFICINA);

        ServiceExecution worker = ServiceExecution.checkIn(s, a, utc("08:55"));
        ServiceExecution corrected = ServiceExecution.byOffice(s, a, worker, utc("08:55"), utc("11:10"), null, now);
        assertThat(corrected.startSource()).isEqualTo(ExecutionSource.TRABAJADOR); // la entrada no cambió
        assertThat(corrected.endSource()).isEqualTo(ExecutionSource.OFICINA);

        assertThatThrownBy(() -> ServiceExecution.byOffice(s, a, null, utc("11:00"), utc("10:00"), null, now))
            .isInstanceOf(ExecutionRuleException.class).hasMessageContaining("posterior");
        assertThatThrownBy(() -> ServiceExecution.byOffice(s, a, null, utc("09:00"), utc("16:00"), null, now))
            .isInstanceOf(ExecutionRuleException.class).hasMessageContaining("aún no han pasado");
        Instant nextDay = Instant.parse("2026-12-02T12:00:00Z");
        assertThatThrownBy(() -> ServiceExecution.byOffice(s, a, null, Instant.parse("2026-12-02T09:00:00Z"),
            Instant.parse("2026-12-02T11:00:00Z"), null, nextDay))
            .isInstanceOf(ExecutionRuleException.class).hasMessageContaining("12 horas");
    }

    @Test
    void completedServicesCannotBeCancelledOrRescheduled() {
        CareService done = service(ServiceStatus.ASIGNADO).completed();
        assertThat(done.status()).isEqualTo(ServiceStatus.REALIZADO);
        assertThatThrownBy(() -> done.cancel("motivo", utc("15:00")))
            .isInstanceOf(com.somoscuidadores.pv.scheduling.domain.exception.ServiceStateException.class);
        assertThatThrownBy(() -> done.reschedule(done.serviceTypeId(), SCHEDULE, null, utc("15:00")))
            .isInstanceOf(com.somoscuidadores.pv.scheduling.domain.exception.ServiceStateException.class);
        assertThatThrownBy(() -> service(ServiceStatus.PENDIENTE).completed())
            .isInstanceOf(com.somoscuidadores.pv.scheduling.domain.exception.ServiceStateException.class);
    }
}
