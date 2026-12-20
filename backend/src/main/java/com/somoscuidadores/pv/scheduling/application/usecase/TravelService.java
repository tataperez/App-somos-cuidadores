package com.somoscuidadores.pv.scheduling.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.scheduling.application.port.input.TravelUseCase;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository;
import com.somoscuidadores.pv.scheduling.application.port.output.TravelRepository;
import com.somoscuidadores.pv.scheduling.domain.exception.ExecutionRuleException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceNotFoundException;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentStatus;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.WorkerInfo;
import com.somoscuidadores.pv.workers.domain.exception.WorkerProfileNotLinkedException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Iniciar desplazamiento» → «He llegado». Las horas las pone el servidor (o el móvil si fue sin conexión,
 * validadas como en el fichaje). No se usa la ubicación.
 */
@Service
public class TravelService implements TravelUseCase {

    private final ServiceRepository services;
    private final TravelRepository travels;
    private final WorkerDirectoryUseCase workers;
    private final RecordAuditEventUseCase audit;
    private final ServiceNotices notices;
    private final Clock clock;

    public TravelService(ServiceRepository services, TravelRepository travels, WorkerDirectoryUseCase workers,
                         RecordAuditEventUseCase audit, ServiceNotices notices, Clock clock) {
        this.services = services;
        this.travels = travels;
        this.workers = workers;
        this.audit = audit;
        this.notices = notices;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ServiceTravel start(UUID serviceId, Instant occurredAt, Actor actor) {
        WorkerInfo me = me(actor);
        CareService s = lock(serviceId);
        Assignment a = myActiveAssignment(s, me);
        if (services.findExecution(serviceId).isPresent()) {
            throw new ExecutionRuleException("servicio-ya-iniciado",
                "Ya fichaste la entrada de este servicio: el desplazamiento era antes.");
        }
        if (travels.find(serviceId).isPresent()) {
            throw new ExecutionRuleException("desplazamiento-ya-iniciado", "Ya iniciaste el desplazamiento a este servicio.");
        }
        ServiceTravel t = ServiceTravel.start(s, a, occurredAt, clock.instant());
        travels.insert(t);
        record(actor, "DESPLAZAMIENTO_INICIADO", serviceId, Changes.fields("trabajador", me.fullName(),
            "inicio", t.startedAt().toString(), "sinConexionRecibidaA", str(t.startedSyncedAt())));
        return t;
    }

    @Override
    @Transactional
    public ServiceTravel arrive(UUID serviceId, Instant occurredAt, Actor actor) {
        WorkerInfo me = me(actor);
        CareService s = lock(serviceId);
        myActiveAssignment(s, me);
        ServiceTravel t = travels.find(serviceId).orElseThrow(() ->
            new ExecutionRuleException("sin-desplazamiento", "Primero inicia el desplazamiento."));
        ServiceTravel arrived = t.arrive(occurredAt, clock.instant());
        travels.update(arrived, t.version());
        record(actor, "LLEGADA_REGISTRADA", serviceId, Changes.fields("trabajador", me.fullName(),
            "llegada", arrived.arrivedAt().toString(), "minutosDesplazamiento", arrived.travelMinutes(),
            "sinConexionRecibidaA", str(arrived.arrivedSyncedAt())));
        notices.arrived(s, me, arrived);
        return arrived;
    }

    // ------------------------------------------------------------------ auxiliares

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

    private static String str(Instant i) {
        return i == null ? null : i.toString();
    }

    private void record(Actor actor, String action, UUID serviceId, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, SchedulingService.ENTITY,
            serviceId.toString(), changes, actor.ipAddress()));
    }
}
