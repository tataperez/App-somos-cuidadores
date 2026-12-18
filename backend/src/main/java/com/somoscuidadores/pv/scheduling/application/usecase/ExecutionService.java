package com.somoscuidadores.pv.scheduling.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.mileage.application.port.input.RecordMileageUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceDetail;
import com.somoscuidadores.pv.scheduling.application.port.input.ServiceExecutionUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase.AgendaItem;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository;
import com.somoscuidadores.pv.scheduling.application.port.output.TravelRepository;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository.PreviousService;
import com.somoscuidadores.pv.scheduling.domain.exception.ExecutionRuleException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceNotFoundException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceStateException;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentStatus;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceExecution;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceSchedule;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceStatus;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.WorkerInfo;
import com.somoscuidadores.pv.workers.domain.exception.WorkerProfileNotLinkedException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fichaje del trabajador y registro de horas por la oficina. Al completarse un servicio se dan de alta sus km:
 * el desplazamiento desde el servicio anterior del mismo día (calculado por mapas o pendiente de entrada manual) y
 * los km declarados durante el servicio.
 */
@Service
public class ExecutionService implements ServiceExecutionUseCase {

    private final ServiceRepository services;
    private final ManageServicesUseCase manageServices;
    private final WorkerDirectoryUseCase workers;
    private final RecordMileageUseCase mileage;
    private final RecordAuditEventUseCase audit;
    private final ServiceNotices notices;
    private final TravelRepository travels;
    private final Clock clock;

    public ExecutionService(ServiceRepository services, ManageServicesUseCase manageServices,
                            WorkerDirectoryUseCase workers, RecordMileageUseCase mileage,
                            RecordAuditEventUseCase audit, ServiceNotices notices, TravelRepository travels,
                            Clock clock) {
        this.services = services;
        this.manageServices = manageServices;
        this.workers = workers;
        this.mileage = mileage;
        this.audit = audit;
        this.notices = notices;
        this.travels = travels;
        this.clock = clock;
    }

    // ================================================================== trabajador

    @Override
    @Transactional
    public AgendaItem checkIn(UUID serviceId, Instant occurredAt, Actor actor) {
        WorkerInfo me = me(actor);
        CareService s = lock(serviceId);
        Assignment a = myActiveAssignment(s, me);
        Optional<ServiceExecution> existing = services.findExecution(serviceId);
        if (existing.isPresent()) {
            throw new ExecutionRuleException("entrada-ya-fichada", "Ya fichaste la entrada de este servicio.");
        }
        ServiceExecution e = ServiceExecution.checkIn(s, a, occurredAt, clock.instant());
        services.insertExecution(e);
        record(actor, "ENTRADA_FICHADA", serviceId, Changes.fields("trabajador", me.fullName(),
            "entrada", e.actualStart().toString(), "sinConexionRecibidaA", str(e.startSyncedAt())));
        return agendaItem(me, s);
    }

    @Override
    @Transactional
    public AgendaItem checkOut(UUID serviceId, String note, BigDecimal serviceKm, Instant occurredAt, Actor actor) {
        WorkerInfo me = me(actor);
        CareService s = lock(serviceId);
        Assignment a = myActiveAssignment(s, me);
        ServiceExecution e = services.findExecution(serviceId).orElseThrow(() ->
            new ExecutionRuleException("sin-entrada", "Primero ficha la entrada del servicio."));
        ServiceExecution next = e.checkOut(occurredAt, clock.instant(), note);
        services.updateExecution(next, e.version());
        services.update(s.completed(), s.version());
        record(actor, "SALIDA_FICHADA", serviceId, Changes.fields("trabajador", me.fullName(),
            "salida", next.actualEnd().toString(), "minutosReales", next.actualMinutes(),
            "kmDurante", serviceKm == null ? null : serviceKm.toPlainString(), "nota", next.note(),
            "sinConexionRecibidaA", str(next.endSyncedAt())));
        afterCompletion(s, a, serviceKm);
        // Misma transacción: si algo falla no queda ni la finalización ni los avisos; la clave evita duplicados
        notices.completed(s, me, next, travels.find(serviceId).orElse(null));
        return agendaItem(me, s);
    }

    // ================================================================== oficina

    @Override
    @Transactional
    public ServiceDetail recordByOffice(UUID serviceId, ExecutionInput in, Actor actor) {
        CareService s = lock(serviceId);
        if (s.status() != ServiceStatus.ASIGNADO && s.status() != ServiceStatus.REALIZADO) {
            throw new ServiceStateException();
        }
        Assignment a = services.assignmentsOf(serviceId).stream()
            .filter(x -> x.status() == AssignmentStatus.ACTIVA).findFirst().orElseThrow(ServiceStateException::new);
        String reason = Fields.required(in.reason(), "El motivo", 500);
        ServiceSchedule actual = ServiceSchedule.of(in.date(), in.startTime(), in.endTime());
        ServiceExecution current = services.findExecution(serviceId).orElse(null);
        ServiceExecution next = ServiceExecution.byOffice(s, a, current, actual.start(), actual.end(), in.note(),
            clock.instant());
        if (current == null) {
            services.insertExecution(next);
        } else {
            services.updateExecution(next, current.version());
        }
        if (s.status() == ServiceStatus.ASIGNADO) {
            services.update(s.completed(), s.version());
        }
        Map<String, Object> changes = Changes.diff(
            Changes.fields("entrada", current == null ? null : current.actualStart().toString(),
                "salida", current == null || current.actualEnd() == null ? null : current.actualEnd().toString()),
            Changes.fields("entrada", next.actualStart().toString(), "salida", next.actualEnd().toString()),
            java.util.Set.of());
        changes.put("motivo", reason);
        if (in.serviceKm() != null) {
            changes.put("kmDurante", in.serviceKm().toPlainString());
        }
        record(actor, current == null || !current.finished() ? "HORAS_REALES_REGISTRADAS" : "HORAS_REALES_CORREGIDAS",
            serviceId, changes);
        afterCompletion(s, a, in.serviceKm());
        return manageServices.get(serviceId);
    }

    // ================================================================== auxiliares

    /** Km del servicio realizado: desplazamiento desde el anterior del mismo día y km declarados durante él. */
    private void afterCompletion(CareService s, Assignment a, BigDecimal serviceKm) {
        Instant dayStart = s.schedule().start().atZone(BusinessTime.ZONE).toLocalDate()
            .atStartOfDay(BusinessTime.ZONE).toInstant();
        Optional<PreviousService> previous = services.previousService(a.workerId(), s.id(), dayStart,
            s.schedule().start());
        previous.filter(p -> !ScheduleConflicts.sameAddress(p.address(), s.address()))
            .ifPresent(p -> mileage.recordTravel(a.id(), s.id(), a.workerId(), p.address(), s.address()));
        mileage.declareServiceKm(a.id(), s.id(), a.workerId(), serviceKm);
    }

    private WorkerInfo me(Actor actor) {
        return workers.findByUser(actor.userId()).orElseThrow(WorkerProfileNotLinkedException::new);
    }

    private CareService lock(UUID id) {
        return services.lockById(id).orElseThrow(ServiceNotFoundException::new);
    }

    /** Un servicio que no es suyo se trata como inexistente (404), sin revelar que existe. */
    private Assignment myActiveAssignment(CareService s, WorkerInfo me) {
        return services.assignmentsOf(s.id()).stream()
            .filter(x -> x.status() == AssignmentStatus.ACTIVA && x.workerId().equals(me.id()))
            .findFirst().orElseThrow(ServiceNotFoundException::new);
    }

    private AgendaItem agendaItem(WorkerInfo me, CareService s) {
        return services.agendaOf(me.id(), s.schedule().start(), s.schedule().end()).stream()
            .filter(i -> i.serviceId().equals(s.id())).findFirst().orElseThrow();
    }

    private static String str(Instant i) {
        return i == null ? null : i.toString();
    }

    private void record(Actor actor, String action, UUID serviceId, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, SchedulingService.ENTITY,
            serviceId.toString(), changes, actor.ipAddress()));
    }
}
