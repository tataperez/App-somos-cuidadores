package com.somoscuidadores.pv.scheduling.application.usecase;

import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase;
import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase.RecipientInfo;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase.Message;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase;
import com.somoscuidadores.pv.scheduling.application.port.output.CarePeriodRepository;
import com.somoscuidadores.pv.scheduling.domain.exception.CarePeriodNotFoundException;
import com.somoscuidadores.pv.scheduling.domain.exception.RecipientNotSchedulableException;
import com.somoscuidadores.pv.scheduling.domain.exception.ScheduleConflictException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceTypeNotFoundException;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriod;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodEventKind;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodStatus;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceSchedule;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.domain.exception.BusinessRuleException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.WorkerInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asistencia hospitalaria por periodos. Cada día es un servicio normal (reutiliza las reglas de agenda de
 * {@link SchedulingService}); el periodo solo coordina los días, guarda el historial y avisa una vez.
 */
@Service
public class CarePeriodService implements ManageCarePeriodsUseCase {

    static final String HOSPITAL_TYPE_CODE = "ASISTENCIA_HOSPITALARIA";
    static final String OFFICE_LINK = "/panel/hospitalaria/";
    private static final Locale ES = Locale.of("es", "ES");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", ES);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM", ES);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm", ES);

    private final CarePeriodRepository periods;
    private final SchedulingService scheduling;
    private final CareRecipientDirectoryUseCase recipients;
    private final SendNotificationsUseCase notifications;
    private final Clock clock;
    private final LocalTime reminderTime;

    public CarePeriodService(CarePeriodRepository periods, SchedulingService scheduling,
                             CareRecipientDirectoryUseCase recipients, SendNotificationsUseCase notifications,
                             Clock clock, @Value("${app.notifications.period-reminder-time:09:00}") LocalTime reminderTime) {
        this.periods = periods;
        this.scheduling = scheduling;
        this.recipients = recipients;
        this.notifications = notifications;
        this.clock = clock;
        this.reminderTime = reminderTime;
    }

    // ================================================================== consulta

    @Override
    @Transactional(readOnly = true)
    public List<PeriodSummary> list(CarePeriodStatus status) {
        return periods.list(status, today());
    }

    @Override
    @Transactional(readOnly = true)
    public PeriodDetail get(UUID periodId) {
        return detail(periods.find(periodId).orElseThrow(CarePeriodNotFoundException::new));
    }

    // ================================================================== alta

    @Override
    @Transactional
    public PeriodDetail create(PeriodInput in, Actor actor) {
        if (in.careRecipientId() == null) {
            throw new InvalidInputException("campo-obligatorio", "Elige el paciente.");
        }
        RecipientInfo r = recipients.find(in.careRecipientId()).orElseThrow(RecipientNotSchedulableException::new);
        if (!r.schedulable()) {
            throw new RecipientNotSchedulableException();
        }
        UUID typeId = in.serviceTypeId() != null ? in.serviceTypeId()
            : periods.typeIdByCode(HOSPITAL_TYPE_CODE).orElseThrow(ServiceTypeNotFoundException::new);
        ServiceType type = scheduling.periodType(typeId);
        WorkerInfo worker = in.workerId() == null ? null : scheduling.periodWorker(in.workerId());
        String place = in.place() == null || in.place().isBlank() ? r.address() : in.place();
        Instant now = clock.instant();
        CarePeriod p = CarePeriod.create(r.id(), r.clientId(), type.id(), worker == null ? null : worker.id(),
            in.startDate(), in.expectedEndDate(), in.shiftStart(), in.shiftEnd(), place, in.notes(), today(),
            actor.userId(), now);
        periods.insert(p);
        periods.insertEvent(p.id(), CarePeriodEventKind.ALTA, null, p.expectedEndDate(), p.workerId(), null,
            actor.userId(), now);
        generateDays(p, r, type, p.startDate(), p.expectedEndDate(), worker, actor);
        if (worker != null) {
            notifyWorker(worker, NotificationKind.SERVICIO_CONFIRMADO, "Asistencia hospitalaria asignada",
                describe(p, r) + "\nCada día aparece en tu agenda.", "PERIODO_ASIGNADO:" + p.id() + ":" + worker.id() + ":0");
        }
        return detail(p);
    }

    // ================================================================== decisiones de la oficina

    @Override
    @Transactional
    public PeriodDetail changeEnd(UUID periodId, long expectedVersion, LocalDate newEnd, String note, Actor actor) {
        CarePeriod p = lock(periodId, expectedVersion);
        CarePeriod next = p.withExpectedEnd(newEnd, today());
        String why = Fields.optional(note, "La nota", 500);
        boolean extension = newEnd.isAfter(p.expectedEndDate());
        if (extension) {
            WorkerInfo worker = p.workerId() == null ? null : scheduling.periodWorker(p.workerId());
            generateDays(p, recipient(p), scheduling.periodType(p.serviceTypeId()), p.expectedEndDate().plusDays(1),
                newEnd, worker, actor);
        } else {
            cancelDaysAfter(p, newEnd, "Fin del periodo adelantado al " + newEnd.format(DATE), actor);
        }
        periods.update(next, expectedVersion);
        Instant now = clock.instant();
        periods.insertEvent(p.id(), extension ? CarePeriodEventKind.PRORROGA : CarePeriodEventKind.CAMBIO_FIN,
            p.expectedEndDate(), newEnd, p.workerId(), why, actor.userId(), now);
        retractEndReminder(p);
        if (p.workerId() != null) {
            notifyWorker(scheduling.periodWorkerInfo(p.workerId()), NotificationKind.SERVICIO_MODIFICADO,
                extension ? "Asistencia hospitalaria prorrogada" : "Asistencia hospitalaria: cambia la fecha de fin",
                recipient(p).fullName() + " · " + p.place() + "\nAntes terminaba el " + p.expectedEndDate().format(DATE)
                    + "; ahora " + (extension ? "continúa hasta el " : "termina el ") + newEnd.format(DATE) + ".",
                "PERIODO_FIN_CAMBIO:" + p.id() + ":" + (expectedVersion + 1));
        }
        return get(periodId);
    }

    @Override
    @Transactional
    public PeriodDetail finish(UUID periodId, long expectedVersion, LocalDate lastDay, String note, Actor actor) {
        CarePeriod p = lock(periodId, expectedVersion);
        LocalDate last = lastDay == null ? today() : lastDay;
        if (last.isAfter(p.expectedEndDate())) {
            throw new InvalidInputException("fin-posterior",
                "El último día no puede ser posterior al fin previsto. Para alargarlo, prorroga el periodo.");
        }
        CarePeriod done = p.finish(last);
        String why = Fields.optional(note, "La nota", 500);
        cancelDaysAfter(p, last, "Asistencia finalizada: último día " + last.format(DATE), actor);
        periods.update(done, expectedVersion);
        periods.insertEvent(p.id(), CarePeriodEventKind.FINALIZADO, p.expectedEndDate(), last, p.workerId(), why,
            actor.userId(), clock.instant());
        retractEndReminder(p);
        if (p.workerId() != null) {
            notifyWorker(scheduling.periodWorkerInfo(p.workerId()), NotificationKind.SERVICIO_MODIFICADO,
                "Fin de la asistencia hospitalaria", recipient(p).fullName() + " · " + p.place()
                    + "\nÚltimo día de asistencia: " + last.format(DATE) + ".", "PERIODO_FINALIZADO:" + p.id());
        }
        return get(periodId);
    }

    @Override
    @Transactional
    public PeriodDetail assignWorker(UUID periodId, long expectedVersion, UUID workerId, String note, Actor actor) {
        CarePeriod p = lock(periodId, expectedVersion);
        p.requireActive();
        if (workerId == null) {
            throw new InvalidInputException("campo-obligatorio", "Elige el trabajador.");
        }
        if (workerId.equals(p.workerId())) {
            throw new InvalidInputException("mismo-trabajador", "Ese trabajador ya tiene asignado el periodo.");
        }
        WorkerInfo worker = scheduling.periodWorker(workerId);
        String why = Fields.optional(note, "La nota", 500);
        List<PeriodDay> pending = upcomingDays(p);
        if (pending.isEmpty()) {
            throw new BusinessRuleException("sin-dias", "No quedan días por empezar en este periodo.");
        }
        List<String> problems = new ArrayList<>();
        for (PeriodDay d : pending) {
            if ("ASIGNADO".equals(d.status())) {
                scheduling.unassignPeriodDay(d.serviceId(), "Cambio de trabajador del periodo", actor);
            }
            List<String> conflicts = scheduling.blockingConflicts(worker, d.serviceId());
            if (conflicts.isEmpty()) {
                scheduling.assignPeriodDay(d.serviceId(), worker, actor);
            } else {
                problems.add(d.day().format(SHORT) + ": " + String.join(" ", conflicts));
            }
        }
        if (!problems.isEmpty()) {
            throw new ScheduleConflictException(worker.fullName(), problems);
        }
        periods.update(p.withWorker(worker.id()), expectedVersion);
        periods.insertEvent(p.id(), CarePeriodEventKind.TRABAJADOR_ASIGNADO, null, null, worker.id(), why,
            actor.userId(), clock.instant());
        RecipientInfo r = recipient(p);
        notifyWorker(worker, NotificationKind.SERVICIO_CONFIRMADO, "Asistencia hospitalaria asignada",
            describe(p, r) + "\nDesde el " + pending.get(0).day().format(DATE) + ". Cada día aparece en tu agenda.",
            "PERIODO_ASIGNADO:" + p.id() + ":" + worker.id() + ":" + (expectedVersion + 1));
        if (p.workerId() != null) {
            notifyRemoved(p, r, expectedVersion);
        }
        return get(periodId);
    }

    @Override
    @Transactional
    public PeriodDetail removeWorker(UUID periodId, long expectedVersion, String note, Actor actor) {
        CarePeriod p = lock(periodId, expectedVersion);
        p.requireActive();
        if (p.workerId() == null) {
            throw new BusinessRuleException("sin-trabajador", "El periodo no tiene trabajador asignado.");
        }
        String why = Fields.optional(note, "La nota", 500);
        for (PeriodDay d : upcomingDays(p)) {
            if ("ASIGNADO".equals(d.status())) {
                scheduling.unassignPeriodDay(d.serviceId(), why == null ? "Trabajador retirado del periodo" : why, actor);
            }
        }
        periods.update(p.withWorker(null), expectedVersion);
        periods.insertEvent(p.id(), CarePeriodEventKind.TRABAJADOR_RETIRADO, null, null, p.workerId(), why,
            actor.userId(), clock.instant());
        notifyRemoved(p, recipient(p), expectedVersion);
        return get(periodId);
    }

    @Override
    @Transactional
    public PeriodDetail keepActive(UUID periodId, long expectedVersion, String note, Actor actor) {
        CarePeriod p = lock(periodId, expectedVersion);
        p.requireActive();
        periods.update(p, expectedVersion);
        periods.insertEvent(p.id(), CarePeriodEventKind.MANTENER, null, p.expectedEndDate(), p.workerId(),
            Fields.optional(note, "La nota", 500), actor.userId(), clock.instant());
        retractEndReminder(p);
        return get(periodId);
    }

    // ================================================================== aviso de la víspera

    @Override
    @Transactional
    public int sendEndReminders() {
        ZonedDateTime now = clock.instant().atZone(BusinessTime.ZONE);
        if (now.toLocalTime().isBefore(reminderTime)) {
            return 0;
        }
        LocalDate tomorrow = now.toLocalDate().plusDays(1);
        int sent = 0;
        for (CarePeriod p : periods.activeEndingOn(tomorrow)) {
            PeriodSummary s = periods.summary(p.id(), now.toLocalDate()).orElseThrow();
            String worker = s.workerName() == null ? "(sin trabajador asignado)" : s.workerName();
            String body = "Recordatorio: mañana finaliza el periodo previsto de asistencia hospitalaria del trabajador "
                + worker + ". Verificar si el paciente continúa hospitalizado o si recibió el alta. Gestionar la "
                + "finalización o continuidad de la asignación."
                + "\n\nPaciente: " + s.recipientName() + " (" + s.clientName() + ")"
                + "\nLugar: " + p.place()
                + "\nFin previsto: " + p.expectedEndDate().format(DATE);
            notifications.sendToOffice(new Message(NotificationKind.PERIODO_FIN_PREVISTO,
                "Mañana finaliza una asistencia hospitalaria", body, OFFICE_LINK + p.id(), null, endReminderKey(p)));
            sent++;
        }
        return sent;
    }

    static String endReminderKey(CarePeriod p) {
        return endReminderPrefix(p) + p.expectedEndDate();
    }

    private static String endReminderPrefix(CarePeriod p) {
        return "PERIODO_FIN:" + p.id() + ":";
    }

    /** La decisión ya está tomada (o la fecha ha cambiado): el aviso pendiente deja de verse. */
    private void retractEndReminder(CarePeriod p) {
        notifications.retractByKey(endReminderKey(p));
    }

    // ================================================================== auxiliares

    /** Genera un servicio por día (y lo asigna si hay trabajador). Si algún día no puede, no se guarda nada. */
    private void generateDays(CarePeriod p, RecipientInfo r, ServiceType type, LocalDate from, LocalDate to,
                              WorkerInfo worker, Actor actor) {
        List<String> problems = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            CareService s = scheduling.createPeriodDay(r, type, ServiceSchedule.of(d, p.shiftStart(), p.shiftEnd()),
                p.place(), p.notes(), actor);
            periods.linkService(s.id(), p.id(), d);
            if (worker != null) {
                List<String> conflicts = scheduling.blockingConflicts(worker, s.id());
                if (conflicts.isEmpty()) {
                    scheduling.assignPeriodDay(s.id(), worker, actor);
                } else {
                    problems.add(d.format(SHORT) + ": " + String.join(" ", conflicts));
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ScheduleConflictException(worker.fullName(), problems);
        }
    }

    /** Cancela los días posteriores a {@code last}; si alguno ya empezó, no se puede. */
    private void cancelDaysAfter(CarePeriod p, LocalDate last, String reason, Actor actor) {
        for (PeriodDay d : periods.days(p.id())) {
            if (d.day().isAfter(last) && !scheduling.cancelPeriodDay(d.serviceId(), reason, actor)) {
                throw new BusinessRuleException("dia-iniciado", "El día " + d.day().format(DATE)
                    + " ya ha empezado o se ha realizado: el último día no puede ser anterior.");
            }
        }
    }

    /** Días que aún no han empezado ni terminado su hora (se pueden reasignar). */
    private List<PeriodDay> upcomingDays(CarePeriod p) {
        Instant now = clock.instant();
        return periods.days(p.id()).stream()
            .filter(d -> d.end().isAfter(now))
            .filter(d -> List.of("PENDIENTE", "OFERTADO", "ASIGNADO").contains(d.status()))
            .filter(d -> !scheduling.periodDayStarted(d.serviceId()))
            .toList();
    }

    private void notifyRemoved(CarePeriod p, RecipientInfo r, long version) {
        notifyWorker(scheduling.periodWorkerInfo(p.workerId()), NotificationKind.SERVICIO_CANCELADO,
            "Ya no tienes la asistencia hospitalaria", r.fullName() + " · " + p.place()
                + "\nLa oficina te ha retirado de los días que quedaban de este periodo.",
            "PERIODO_RETIRADO:" + p.id() + ":" + p.workerId() + ":" + version);
    }

    private void notifyWorker(WorkerInfo w, NotificationKind kind, String title, String body, String key) {
        if (w != null && w.userId() != null) {
            notifications.send(List.of(w.userId()), new Message(kind, title, body, ServiceNotices.WORKER_LINK, null, key));
        }
    }

    private static String describe(CarePeriod p, RecipientInfo r) {
        return "Paciente: " + r.fullName() + "\nLugar: " + p.place()
            + "\nDel " + p.startDate().format(DATE) + " al " + p.expectedEndDate().format(DATE) + " (fin previsto)"
            + "\nTurno: " + p.shiftStart().format(HOUR) + "–" + p.shiftEnd().format(HOUR)
            + (p.notes() == null ? "" : "\nNotas: " + p.notes());
    }

    private CarePeriod lock(UUID id, long expectedVersion) {
        CarePeriod p = periods.lock(id).orElseThrow(CarePeriodNotFoundException::new);
        if (p.version() != expectedVersion) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
        return p;
    }

    private RecipientInfo recipient(CarePeriod p) {
        return recipients.find(p.careRecipientId()).orElseThrow(RecipientNotSchedulableException::new);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BusinessTime.ZONE));
    }

    private PeriodDetail detail(CarePeriod p) {
        PeriodSummary s = periods.summary(p.id(), today()).orElseThrow(CarePeriodNotFoundException::new);
        CarePeriod fresh = periods.find(p.id()).orElseThrow(CarePeriodNotFoundException::new);
        String typeName = scheduling.typeName(fresh.serviceTypeId());
        return new PeriodDetail(s, fresh.clientId(), fresh.serviceTypeId(), typeName, fresh.notes(), fresh.version(),
            periods.days(p.id()), periods.events(p.id()));
    }
}
