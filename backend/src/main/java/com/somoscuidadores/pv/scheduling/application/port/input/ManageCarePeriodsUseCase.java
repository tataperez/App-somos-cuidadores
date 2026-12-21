package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodStatus;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * Asistencia hospitalaria por periodos (oficina). Cada día del periodo es un servicio asignado al trabajador del
 * periodo; las decisiones (prorrogar, cambiar el fin, retirar o cambiar al trabajador, mantener, finalizar) quedan
 * en el historial. Nada se finaliza ni se retira solo: la víspera del fin previsto la oficina recibe un aviso.
 */
public interface ManageCarePeriodsUseCase {

    List<PeriodSummary> list(CarePeriodStatus status);

    PeriodDetail get(UUID periodId);

    PeriodDetail create(PeriodInput input, Actor actor);

    /** Prórroga (fecha posterior) o adelanto (anterior) del fin previsto. */
    PeriodDetail changeEnd(UUID periodId, long expectedVersion, LocalDate newEnd, String note, Actor actor);

    /** Confirma el fin: {@code lastDay} (por defecto hoy) es el último día con asistencia. */
    PeriodDetail finish(UUID periodId, long expectedVersion, LocalDate lastDay, String note, Actor actor);

    /** Asigna (o cambia) el trabajador de los días que aún no han empezado. */
    PeriodDetail assignWorker(UUID periodId, long expectedVersion, UUID workerId, String note, Actor actor);

    /** Retira al trabajador de los días que aún no han empezado (quedan pendientes de asignar). */
    PeriodDetail removeWorker(UUID periodId, long expectedVersion, String note, Actor actor);

    /** El paciente sigue ingresado y se mantiene tal cual: queda anotado y se retira el aviso de fin previsto. */
    PeriodDetail keepActive(UUID periodId, long expectedVersion, String note, Actor actor);

    /** Avisa a la oficina la víspera del fin previsto (desde la hora configurada). @return avisos nuevos */
    int sendEndReminders();

    /**
     * @param serviceTypeId opcional: por defecto «Asistencia hospitalaria»
     * @param workerId      opcional: sin trabajador, los días quedan pendientes de asignar
     * @param place         hospital, planta, habitación...
     */
    record PeriodInput(UUID careRecipientId, UUID serviceTypeId, UUID workerId, LocalDate startDate,
                       LocalDate expectedEndDate, LocalTime shiftStart, LocalTime shiftEnd, String place,
                       String notes) {
    }

    record PeriodSummary(UUID id, UUID careRecipientId, String recipientName, String clientName, UUID workerId,
                         String workerName, LocalDate startDate, LocalDate expectedEndDate, LocalDate actualEndDate,
                         LocalTime shiftStart, LocalTime shiftEnd, String place, CarePeriodStatus status,
                         int extensions, boolean endsTomorrow, boolean pastExpectedEnd) {
    }

    record PeriodDetail(PeriodSummary period, UUID clientId, UUID serviceTypeId, String typeName, String notes,
                        long version, List<PeriodDay> days, List<PeriodEvent> events) {
    }

    /** Un día del periodo (un servicio). */
    record PeriodDay(UUID serviceId, LocalDate day, Instant start, Instant end, String status, UUID workerId,
                     String workerName, Long actualMinutes) {
    }

    record PeriodEvent(String kind, String label, Instant at, LocalDate previousEnd, LocalDate newEnd,
                       String workerName, String note, String actorName) {
    }
}
