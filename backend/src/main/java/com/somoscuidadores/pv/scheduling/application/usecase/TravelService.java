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
import com.somoscuidadores.pv.scheduling.domain.model.GpsTrack;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.WorkerInfo;
import com.somoscuidadores.pv.workers.domain.exception.WorkerProfileNotLinkedException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Iniciar desplazamiento» → puntos GPS → «He llegado». Las horas las pone el servidor (o el móvil si fue sin
 * conexión, validadas como en el fichaje). El GPS se filtra con {@link GpsTrack}; sus km son un control.
 */
@Service
public class TravelService implements TravelUseCase {

    /** Puntos por lote: un móvil envía cada pocos segundos; más que esto no es un desplazamiento real. */
    static final int MAX_BATCH = 500;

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
    public ServiceTravel start(UUID serviceId, PositionInput position, Instant occurredAt, Actor actor) {
        WorkerInfo me = me(actor);
        if (travels.noticeAcceptedAt(me.id(), NOTICE_VERSION).isEmpty()) {
            throw new ExecutionRuleException("aviso-ubicacion-pendiente",
                "Antes de usar tu ubicación, lee y acepta el aviso sobre la geolocalización.");
        }
        CareService s = lock(serviceId);
        Assignment a = myActiveAssignment(s, me);
        if (services.findExecution(serviceId).isPresent()) {
            throw new ExecutionRuleException("servicio-ya-iniciado",
                "Ya fichaste la entrada de este servicio: el desplazamiento era antes.");
        }
        if (travels.find(serviceId).isPresent()) {
            throw new ExecutionRuleException("desplazamiento-ya-iniciado", "Ya iniciaste el desplazamiento a este servicio.");
        }
        Instant now = clock.instant();
        ServiceTravel t = ServiceTravel.start(s, a, occurredAt, now, position(position));
        travels.insert(t);
        if (position != null && position.present()) {
            t = addGps(t, List.of(new GpsTrack.Point(t.startedAt(), position.lat(), position.lng(), position.accuracy())), now);
        }
        record(actor, "DESPLAZAMIENTO_INICIADO", serviceId, Changes.fields("trabajador", me.fullName(),
            "inicio", t.startedAt().toString(), "sinConexionRecibidaA", str(t.startedSyncedAt()),
            "ubicacion", position != null && position.present() ? "sí" : "sin permiso o sin señal"));
        return t;
    }

    @Override
    @Transactional
    public ServiceTravel addPoints(UUID serviceId, List<PointInput> points, Actor actor) {
        WorkerInfo me = me(actor);
        CareService s = lock(serviceId);
        myActiveAssignment(s, me);
        ServiceTravel t = travels.find(serviceId).orElseThrow(() ->
            new ExecutionRuleException("sin-desplazamiento", "Primero inicia el desplazamiento."));
        if (t.arrived() || points == null || points.isEmpty()) {
            return t; // puntos que llegan tarde (sin conexión) tras la llegada: no suman
        }
        if (points.size() > MAX_BATCH) {
            throw new ExecutionRuleException("demasiados-puntos", "Demasiados puntos GPS en un envío.");
        }
        return addGps(t, points.stream().map(p -> new GpsTrack.Point(p.at(), p.lat(), p.lng(), p.accuracy())).toList(),
            clock.instant());
    }

    @Override
    @Transactional
    public ServiceTravel arrive(UUID serviceId, PositionInput position, Instant occurredAt, Actor actor) {
        WorkerInfo me = me(actor);
        CareService s = lock(serviceId);
        myActiveAssignment(s, me);
        ServiceTravel t = travels.find(serviceId).orElseThrow(() ->
            new ExecutionRuleException("sin-desplazamiento", "Primero inicia el desplazamiento."));
        Instant now = clock.instant();
        ServiceTravel arrived = t.arrive(occurredAt, now, position(position));
        if (position != null && position.present()) {
            GpsTrack.Result r = GpsTrack.filter(travels.lastPoint(serviceId).orElse(null),
                List.of(new GpsTrack.Point(arrived.arrivedAt(), position.lat(), position.lng(), position.accuracy())),
                arrived.startedAt(), now);
            travels.insertPoints(serviceId, r.accepted());
            arrived = arrived.withGps(r);
        }
        travels.update(arrived, t.version());
        record(actor, "LLEGADA_REGISTRADA", serviceId, Changes.fields("trabajador", me.fullName(),
            "llegada", arrived.arrivedAt().toString(), "minutosDesplazamiento", arrived.travelMinutes(),
            "kmGps", arrived.gpsKm().toPlainString(), "tramosSinGps", arrived.gpsGaps(),
            "sinConexionRecibidaA", str(arrived.arrivedSyncedAt())));
        notices.arrived(s, me, arrived);
        return arrived;
    }

    @Override
    @Transactional(readOnly = true)
    public NoticeStatus locationNotice(Actor actor) {
        WorkerInfo me = me(actor);
        return new NoticeStatus(NOTICE_VERSION, travels.noticeAcceptedAt(me.id(), NOTICE_VERSION).orElse(null));
    }

    @Override
    @Transactional
    public NoticeStatus acceptLocationNotice(Actor actor) {
        WorkerInfo me = me(actor);
        Instant existing = travels.noticeAcceptedAt(me.id(), NOTICE_VERSION).orElse(null);
        if (existing != null) {
            return new NoticeStatus(NOTICE_VERSION, existing);
        }
        Instant now = clock.instant();
        travels.acceptNotice(me.id(), NOTICE_VERSION, now);
        audit.record(new AuditEvent(actor.userId(), actor.email(), "AVISO_UBICACION_ACEPTADO", "TRABAJADOR",
            me.id().toString(), Map.of("version", NOTICE_VERSION), actor.ipAddress()));
        return new NoticeStatus(NOTICE_VERSION, now);
    }

    // ------------------------------------------------------------------ auxiliares

    private ServiceTravel addGps(ServiceTravel t, List<GpsTrack.Point> points, Instant now) {
        GpsTrack.Result r = GpsTrack.filter(travels.lastPoint(t.serviceId()).orElse(null), points, t.startedAt(), now);
        if (r.accepted().isEmpty() && r.rejected() == 0) {
            return t;
        }
        travels.insertPoints(t.serviceId(), r.accepted());
        ServiceTravel next = t.withGps(r);
        travels.update(next, t.version());
        return travels.find(t.serviceId()).orElse(next);
    }

    private static ServiceTravel.Position position(PositionInput p) {
        return p == null || !p.present() ? null : new ServiceTravel.Position(p.lat(), p.lng(), p.accuracy());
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

    private static String str(Instant i) {
        return i == null ? null : i.toString();
    }

    private void record(Actor actor, String action, UUID serviceId, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, SchedulingService.ENTITY,
            serviceId.toString(), changes, actor.ipAddress()));
    }
}
