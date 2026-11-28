package com.somoscuidadores.pv.scheduling.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase;
import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase.AuditEntry;
import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase;
import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase.RecipientInfo;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServiceTypesUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository;
import com.somoscuidadores.pv.scheduling.domain.exception.AssignmentNotFoundException;
import com.somoscuidadores.pv.scheduling.domain.exception.OfferNotAvailableException;
import com.somoscuidadores.pv.scheduling.domain.exception.RecipientNotSchedulableException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceNotFoundException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceStateException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceTypeCodeExistsException;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceTypeNotFoundException;
import com.somoscuidadores.pv.scheduling.domain.exception.WorkerNotAssignableException;
import com.somoscuidadores.pv.scheduling.domain.exception.WorkerWithoutAccessException;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentStatus;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceSchedule;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceStatus;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.domain.exception.WorkerProfileNotLinkedException;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.WorkerInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SchedulingService implements ManageServicesUseCase, WorkerAgendaUseCase, ManageServiceTypesUseCase {

    static final String ENTITY = "SERVICIO";
    static final int MAX_PROPOSALS = 20;
    static final int MAX_AGENDA_DAYS = 62;

    private final ServiceRepository services;
    private final CareRecipientDirectoryUseCase recipients;
    private final WorkerDirectoryUseCase workers;
    private final RecordAuditEventUseCase audit;
    private final QueryAuditTrailUseCase auditTrail;
    private final Clock clock;

    public SchedulingService(ServiceRepository services, CareRecipientDirectoryUseCase recipients,
                             WorkerDirectoryUseCase workers, RecordAuditEventUseCase audit,
                             QueryAuditTrailUseCase auditTrail, Clock clock) {
        this.services = services;
        this.recipients = recipients;
        this.workers = workers;
        this.audit = audit;
        this.auditTrail = auditTrail;
        this.clock = clock;
    }

    // ================================================================== consulta

    @Override
    @Transactional(readOnly = true)
    public PageResult<ServiceSummary> search(ServiceQuery query, PageQuery page) {
        return services.search(query, page);
    }

    @Override
    @Transactional(readOnly = true)
    public ServiceDetail get(UUID serviceId) {
        return detail(load(serviceId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AuditEntry> history(UUID serviceId) {
        load(serviceId);
        return auditTrail.trail(ENTITY, serviceId.toString());
    }

    // ================================================================== programación

    @Override
    @Transactional
    public ServiceDetail create(ServiceInput in, Actor actor) {
        if (in.careRecipientId() == null) {
            throw new InvalidInputException("campo-obligatorio", "Elige la persona atendida.");
        }
        RecipientInfo r = recipients.find(in.careRecipientId()).orElseThrow(RecipientNotSchedulableException::new);
        if (!r.schedulable()) {
            throw new RecipientNotSchedulableException();
        }
        ServiceType type = activeType(in.serviceTypeId());
        ServiceSchedule schedule = ServiceSchedule.of(in.date(), in.startTime(), in.endTime());
        CareService s = CareService.create(r.id(), r.clientId(), type.id(), schedule, r.address(), in.instructions(),
            actor.userId(), clock.instant());
        services.insert(s);
        record(actor, "SERVICIO_CREADO", s.id(), Changes.fields("personaAtendida", r.fullName(),
            "tipo", type.name(), "inicio", s.schedule().start().toString(), "fin", s.schedule().end().toString()));
        return detail(s);
    }

    @Override
    @Transactional
    public ServiceDetail update(UUID serviceId, long expectedVersion, ServiceInput in, Actor actor) {
        CareService current = lock(serviceId);
        ServiceType type = in.serviceTypeId() == null || in.serviceTypeId().equals(current.serviceTypeId())
            ? services.findType(current.serviceTypeId()).orElseThrow(ServiceTypeNotFoundException::new)
            : activeType(in.serviceTypeId());
        ServiceSchedule schedule = ServiceSchedule.of(in.date(), in.startTime(), in.endTime());
        CareService next = current.reschedule(type.id(), schedule, in.instructions(), clock.instant());
        String oldTypeName = services.findType(current.serviceTypeId()).map(ServiceType::name).orElse("");
        Map<String, Object> changes = Changes.diff(auditFields(current, oldTypeName), auditFields(next, type.name()),
            Set.of());
        if (!changes.isEmpty()) {
            services.update(next, expectedVersion);
            record(actor, "SERVICIO_MODIFICADO", serviceId, changes);
        }
        return get(serviceId);
    }

    // ================================================================== asignación (oficina)

    @Override
    @Transactional
    public ServiceDetail assign(UUID serviceId, UUID workerId, Actor actor) {
        CareService s = lock(serviceId);
        WorkerInfo w = assignableWorker(workerId);
        Instant now = clock.instant();
        CareService next = s.assigned();
        for (Assignment open : openProposals(serviceId)) {
            services.updateAssignment(open.withdraw(now));
        }
        services.insertAssignment(Assignment.direct(serviceId, w.id(), actor.userId(), now));
        services.update(next, s.version());
        record(actor, "SERVICIO_ASIGNADO", serviceId, Changes.fields("trabajador", w.fullName(), "modo", "DIRECTA"));
        return get(serviceId);
    }

    @Override
    @Transactional
    public ServiceDetail offer(UUID serviceId, Set<UUID> workerIds, Actor actor) {
        if (workerIds == null || workerIds.isEmpty() || workerIds.size() > MAX_PROPOSALS) {
            throw new InvalidInputException("propuesta-invalida",
                "Elige entre 1 y " + MAX_PROPOSALS + " trabajadores para la propuesta.");
        }
        CareService s = lock(serviceId);
        CareService next = s.offered();
        Instant now = clock.instant();
        Set<UUID> alreadyProposed = openProposals(serviceId).stream().map(Assignment::workerId)
            .collect(java.util.stream.Collectors.toSet());
        Map<UUID, WorkerInfo> found = workers.findAll(workerIds);
        List<String> names = new java.util.ArrayList<>();
        for (UUID id : workerIds) {
            WorkerInfo w = found.get(id);
            if (w == null || !w.active()) {
                throw new WorkerNotAssignableException();
            }
            if (!w.hasAccess()) {
                throw new WorkerWithoutAccessException();
            }
            if (!alreadyProposed.contains(id)) {
                services.insertAssignment(Assignment.proposal(serviceId, id, actor.userId(), now));
                names.add(w.fullName());
            }
        }
        if (s.status() != ServiceStatus.OFERTADO) {
            services.update(next, s.version());
        }
        record(actor, "SERVICIO_PROPUESTO", serviceId, Changes.fields("trabajadores", names));
        return get(serviceId);
    }

    @Override
    @Transactional
    public ServiceDetail unassign(UUID serviceId, String reason, Actor actor) {
        CareService s = lock(serviceId);
        Instant now = clock.instant();
        String why = Fields.optional(reason, "El motivo", 500);
        if (s.status() == ServiceStatus.ASIGNADO) {
            Assignment active = activeAssignment(serviceId);
            services.updateAssignment(active.annul(now));
            services.update(s.unassigned(), s.version());
            record(actor, "SERVICIO_DESASIGNADO", serviceId, Changes.fields("trabajador",
                workerName(active.workerId()), "motivo", why));
        } else if (s.status() == ServiceStatus.OFERTADO) {
            for (Assignment open : openProposals(serviceId)) {
                services.updateAssignment(open.withdraw(now));
            }
            services.update(s.noOpenProposals(), s.version());
            record(actor, "PROPUESTAS_RETIRADAS", serviceId, Changes.fields("motivo", why));
        } else {
            throw new ServiceStateException();
        }
        return get(serviceId);
    }

    @Override
    @Transactional
    public ServiceDetail cancel(UUID serviceId, String reason, Actor actor) {
        CareService s = lock(serviceId);
        Instant now = clock.instant();
        CareService cancelled = s.cancel(reason, now);
        for (Assignment a : services.assignmentsOf(serviceId)) {
            if (a.isOpen()) {
                services.updateAssignment(a.annul(now));
            }
        }
        services.update(cancelled, s.version());
        record(actor, "SERVICIO_CANCELADO", serviceId, Changes.fields("motivo", cancelled.cancelReason()));
        return get(serviceId);
    }

    // ================================================================== agenda del trabajador

    @Override
    @Transactional(readOnly = true)
    public List<AgendaItem> myServices(Actor actor, LocalDate from, LocalDate to) {
        WorkerInfo me = me(actor);
        LocalDate f = from == null ? LocalDate.now(clock) : from;
        LocalDate t = to == null || to.isBefore(f) ? f.plusDays(30) : to;
        if (t.isAfter(f.plusDays(MAX_AGENDA_DAYS))) {
            t = f.plusDays(MAX_AGENDA_DAYS);
        }
        return services.agendaOf(me.id(), f.atStartOfDay(BusinessTime.ZONE).toInstant(),
            t.plusDays(1).atStartOfDay(BusinessTime.ZONE).toInstant());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AgendaItem> myOffers(Actor actor) {
        return services.offersOf(me(actor).id(), clock.instant());
    }

    @Override
    @Transactional
    public AgendaItem acceptOffer(UUID assignmentId, String note, Actor actor) {
        WorkerInfo me = me(actor);
        Assignment proposal = myAssignment(assignmentId, me);
        // Bloqueo del servicio: dos aceptaciones simultáneas se serializan y solo la primera gana
        CareService s = lock(proposal.serviceId());
        Assignment current = myAssignment(assignmentId, me);
        Instant now = clock.instant();
        if (s.status() != ServiceStatus.OFERTADO || current.status() != AssignmentStatus.PROPUESTA
            || s.hasStarted(now)) {
            throw new OfferNotAvailableException();
        }
        if (!me.active()) {
            throw new WorkerNotAssignableException();
        }
        services.updateAssignment(current.accept(note, now));
        for (Assignment other : openProposals(s.id())) {
            if (!other.id().equals(current.id())) {
                services.updateAssignment(other.withdraw(now));
            }
        }
        services.update(s.assigned(), s.version());
        record(actor, "PROPUESTA_ACEPTADA", s.id(), Changes.fields("trabajador", me.fullName()));
        return services.agendaOf(me.id(), s.schedule().start(), s.schedule().end()).stream()
            .filter(i -> i.serviceId().equals(s.id())).findFirst().orElseThrow();
    }

    @Override
    @Transactional
    public void rejectOffer(UUID assignmentId, String note, Actor actor) {
        WorkerInfo me = me(actor);
        Assignment proposal = myAssignment(assignmentId, me);
        CareService s = lock(proposal.serviceId());
        Assignment current = myAssignment(assignmentId, me);
        services.updateAssignment(current.reject(note, clock.instant()));
        if (openProposals(s.id()).isEmpty()) {
            CareService next = s.noOpenProposals();
            if (next.status() != s.status()) {
                services.update(next, s.version());
            }
        }
        record(actor, "PROPUESTA_RECHAZADA", s.id(), Changes.fields("trabajador", me.fullName(),
            "motivo", Fields.optional(note, "El motivo", 500)));
    }

    // ================================================================== tipos de servicio

    @Override
    @Transactional(readOnly = true)
    public List<ServiceType> list(boolean includeInactive) {
        return services.types(includeInactive);
    }

    @Override
    @Transactional
    public ServiceType create(String name, Actor actor) {
        ServiceType t = ServiceType.create(name);
        if (services.typeCodeExists(t.code())) {
            throw new ServiceTypeCodeExistsException();
        }
        services.insertType(t);
        audit.record(new AuditEvent(actor.userId(), actor.email(), "TIPO_SERVICIO_CREADO", "TIPO_SERVICIO",
            t.id().toString(), Changes.fields("nombre", t.name()), actor.ipAddress()));
        return t;
    }

    @Override
    @Transactional
    public ServiceType update(UUID id, String name, Boolean active, Actor actor) {
        ServiceType t = services.findType(id).orElseThrow(ServiceTypeNotFoundException::new);
        ServiceType next = name == null ? t : t.withName(name);
        next = active == null ? next : next.withActive(active);
        services.updateType(next);
        audit.record(new AuditEvent(actor.userId(), actor.email(), "TIPO_SERVICIO_MODIFICADO", "TIPO_SERVICIO",
            id.toString(), Changes.diff(Changes.fields("nombre", t.name(), "activo", t.active()),
                Changes.fields("nombre", next.name(), "activo", next.active()), Set.of()), actor.ipAddress()));
        return next;
    }

    // ================================================================== auxiliares

    private CareService load(UUID id) {
        return services.findById(id).orElseThrow(ServiceNotFoundException::new);
    }

    private CareService lock(UUID id) {
        return services.lockById(id).orElseThrow(ServiceNotFoundException::new);
    }

    private ServiceType activeType(UUID typeId) {
        if (typeId == null) {
            throw new InvalidInputException("campo-obligatorio", "Elige el tipo de servicio.");
        }
        return services.findType(typeId).filter(ServiceType::active).orElseThrow(ServiceTypeNotFoundException::new);
    }

    private WorkerInfo assignableWorker(UUID workerId) {
        if (workerId == null) {
            throw new InvalidInputException("campo-obligatorio", "Elige el trabajador.");
        }
        WorkerInfo w = workers.find(workerId).orElseThrow(WorkerNotAssignableException::new);
        if (!w.active()) {
            throw new WorkerNotAssignableException();
        }
        return w;
    }

    private WorkerInfo me(Actor actor) {
        return workers.findByUser(actor.userId()).orElseThrow(WorkerProfileNotLinkedException::new);
    }

    /** Una asignación de otro trabajador se trata como inexistente (404), sin revelar que existe. */
    private Assignment myAssignment(UUID assignmentId, WorkerInfo me) {
        return services.findAssignment(assignmentId).filter(a -> a.workerId().equals(me.id()))
            .orElseThrow(AssignmentNotFoundException::new);
    }

    private List<Assignment> openProposals(UUID serviceId) {
        return services.assignmentsOf(serviceId).stream()
            .filter(a -> a.status() == AssignmentStatus.PROPUESTA).toList();
    }

    private Assignment activeAssignment(UUID serviceId) {
        return services.assignmentsOf(serviceId).stream()
            .filter(a -> a.status() == AssignmentStatus.ACTIVA).findFirst().orElseThrow(ServiceStateException::new);
    }

    private String workerName(UUID workerId) {
        return workers.find(workerId).map(WorkerInfo::fullName).orElse("(desconocido)");
    }

    private ServiceDetail detail(CareService s) {
        String typeName = services.findType(s.serviceTypeId()).map(ServiceType::name).orElse("");
        RecipientInfo r = recipients.find(s.careRecipientId()).orElseThrow();
        List<Assignment> assignments = services.assignmentsOf(s.id());
        Map<UUID, WorkerInfo> names = workers.findAll(assignments.stream().map(Assignment::workerId).toList());
        return new ServiceDetail(s, typeName,
            new RecipientView(r.id(), r.fullName(), r.clientId(), r.clientName(), r.phone(), r.careNotes()),
            assignments.stream().map(a -> new AssignmentView(a,
                names.containsKey(a.workerId()) ? names.get(a.workerId()).fullName() : "(desconocido)")).toList());
    }

    private static Map<String, Object> auditFields(CareService s, String typeName) {
        return Changes.fields("tipo", typeName, "inicio", s.schedule().start().toString(),
            "fin", s.schedule().end().toString(), "instrucciones", s.instructions());
    }

    private void record(Actor actor, String action, UUID serviceId, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, ENTITY, serviceId.toString(), changes,
            actor.ipAddress()));
    }
}
