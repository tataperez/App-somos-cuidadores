package com.somoscuidadores.pv.scheduling.application.usecase;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase;
import com.somoscuidadores.pv.audit.application.port.input.QueryAuditTrailUseCase.AuditEntry;
import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase;
import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase.RecipientInfo;
import com.somoscuidadores.pv.mileage.application.port.input.TravelEstimateUseCase;
import com.somoscuidadores.pv.scheduling.domain.exception.ServiceStartedException;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.TravelTime;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServiceTypesUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository;
import com.somoscuidadores.pv.scheduling.application.port.output.TravelRepository;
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
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.AbsenceSpan;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.BusySlot;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.Candidate;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.Conflict;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.WeeklySlot;
import com.somoscuidadores.pv.scheduling.domain.exception.ScheduleConflictException;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.AbsencePeriod;
import com.somoscuidadores.pv.workers.domain.model.AbsenceStatus;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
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
public class SchedulingService implements ManageServicesUseCase, WorkerAgendaUseCase, ManageServiceTypesUseCase,
    CompletedServicesQuery {

    static final String ENTITY = "SERVICIO";
    static final int MAX_PROPOSALS = 20;
    static final int MAX_AGENDA_DAYS = 62;

    private final ServiceRepository services;
    private final CareRecipientDirectoryUseCase recipients;
    private final WorkerDirectoryUseCase workers;
    private final RecordAuditEventUseCase audit;
    private final QueryAuditTrailUseCase auditTrail;
    private final Clock clock;
    private final TravelRepository travels;
    private final TravelEstimateUseCase travel;
    private final Duration travelBuffer;
    private final Duration travelSlack;
    private final Duration lookaround;
    private final ServiceNotices notices;

    /**
     * @param travelBuffer margen entre direcciones distintas si no hay ruta (sin proveedor o si falla)
     * @param travelSlack  margen que se suma al tiempo de una ruta real (aparcar, llegar a la puerta)
     * @param lookaround   cuánto antes y después del servicio se buscan otros servicios con los que pueda chocar
     */
    public SchedulingService(ServiceRepository services, CareRecipientDirectoryUseCase recipients,
                             WorkerDirectoryUseCase workers, RecordAuditEventUseCase audit,
                             QueryAuditTrailUseCase auditTrail, Clock clock, TravelEstimateUseCase travel,
                             @Value("${app.scheduling.travel-buffer:PT30M}") Duration travelBuffer,
                             @Value("${app.scheduling.travel-slack:PT10M}") Duration travelSlack,
                             @Value("${app.scheduling.travel-lookaround:PT3H}") Duration lookaround,
                             ServiceNotices notices, TravelRepository travels) {
        this.notices = notices;
        this.travels = travels;
        this.travel = travel;
        this.travelBuffer = travelBuffer;
        this.travelSlack = travelSlack;
        this.lookaround = lookaround;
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
        return services.search(query, page, clock.instant());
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
        ServiceSchedule schedule = in.schedule();
        CareService s = CareService.create(r.id(), r.clientId(), type.id(), schedule, r.address(), in.instructions(),
            in.destination(), actor.userId(), clock.instant());
        services.insert(s);
        record(actor, "SERVICIO_CREADO", s.id(), Changes.fields("personaAtendida", r.fullName(),
            "tipo", type.name(), "inicio", s.schedule().start().toString(), "fin", s.schedule().end().toString(),
            "finAbierto", s.schedule().endOpen() ? "sí: el fin es una estimación para planificar" : null));
        return detail(s);
    }

    @Override
    @Transactional
    public ServiceDetail update(UUID serviceId, long expectedVersion, ServiceInput in, Actor actor) {
        CareService current = lock(serviceId);
        ServiceType type = in.serviceTypeId() == null || in.serviceTypeId().equals(current.serviceTypeId())
            ? services.findType(current.serviceTypeId()).orElseThrow(ServiceTypeNotFoundException::new)
            : activeType(in.serviceTypeId());
        ServiceSchedule schedule = in.schedule();
        CareService next = current.reschedule(type.id(), schedule, in.instructions(), in.destination(),
            clock.instant());
        boolean timeChanged = !next.schedule().start().equals(current.schedule().start())
            || !next.schedule().end().equals(current.schedule().end());
        if (timeChanged) {
            requireNotStarted(serviceId);
        }
        if (current.status() == ServiceStatus.ASIGNADO) {
            requireFree(workerInfo(activeAssignment(serviceId).workerId()), next);
        }
        String oldTypeName = services.findType(current.serviceTypeId()).map(ServiceType::name).orElse("");
        Map<String, Object> changes = Changes.diff(auditFields(current, oldTypeName), auditFields(next, type.name()),
            Set.of());
        if (!changes.isEmpty()) {
            services.update(next, expectedVersion);
            record(actor, "SERVICIO_MODIFICADO", serviceId, changes);
            if (current.status() == ServiceStatus.ASIGNADO) {
                // El trabajador lo sabe en la app; si cambió la hora, el recordatorio anterior ya no vale
                notices.modified(current, next, workerInfo(activeAssignment(serviceId).workerId()), timeChanged,
                    expectedVersion + 1);
            }
        }
        return get(serviceId);
    }

    // ================================================================== asignación (oficina)

    @Override
    @Transactional
    public ServiceDetail assign(UUID serviceId, UUID workerId, Actor actor) {
        CareService s = lock(serviceId);
        WorkerInfo w = assignableWorker(workerId);
        CareService next = s.assigned();
        requireFree(w, s);
        Instant now = clock.instant();
        List<Assignment> withdrawn = new java.util.ArrayList<>();
        for (Assignment open : openProposals(serviceId)) {
            services.updateAssignment(open.withdraw(now));
            withdrawn.add(open);
        }
        Assignment direct = Assignment.direct(serviceId, w.id(), actor.userId(), now);
        services.insertAssignment(direct);
        services.update(next, s.version());
        record(actor, "SERVICIO_ASIGNADO", serviceId, Changes.fields("trabajador", w.fullName(), "modo", "DIRECTA"));
        notices.assignedByOffice(s, direct, w, withdrawn);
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
        Map<Assignment, WorkerInfo> created = new java.util.LinkedHashMap<>();
        for (UUID id : workerIds) {
            WorkerInfo w = found.get(id);
            if (w == null || !w.active()) {
                throw new WorkerNotAssignableException();
            }
            if (!w.hasAccess()) {
                throw new WorkerWithoutAccessException();
            }
            List<Conflict> conflicts = conflictsFor(List.of(w.id()), s).get(w.id());
            if (ScheduleConflicts.blocks(conflicts)) {
                throw conflictError(w, conflicts);
            }
            if (!alreadyProposed.contains(id)) {
                Assignment p = Assignment.proposal(serviceId, id, actor.userId(), now);
                services.insertAssignment(p);
                created.put(p, w);
                names.add(w.fullName());
            }
        }
        if (s.status() != ServiceStatus.OFERTADO) {
            services.update(next, s.version());
        }
        record(actor, "SERVICIO_PROPUESTO", serviceId, Changes.fields("trabajadores", names));
        notices.available(s, created);
        return get(serviceId);
    }

    @Override
    @Transactional
    public ServiceDetail publish(UUID serviceId, Actor actor) {
        CareService s = lock(serviceId);
        CareService next = s.offered();
        Instant now = clock.instant();
        if (s.hasStarted(now)) {
            throw new OfferNotAvailableException();
        }
        List<WorkerInfo> all = workers.activeWithAccess();
        Map<UUID, List<Conflict>> conflicts = conflictsFor(all.stream().map(WorkerInfo::id).toList(), s);
        Set<UUID> alreadyProposed = openProposals(serviceId).stream().map(Assignment::workerId)
            .collect(java.util.stream.Collectors.toSet());
        Map<Assignment, WorkerInfo> created = new java.util.LinkedHashMap<>();
        for (WorkerInfo w : all) {
            if (!alreadyProposed.contains(w.id()) && !ScheduleConflicts.blocks(conflicts.get(w.id()))) {
                Assignment p = Assignment.proposal(serviceId, w.id(), actor.userId(), now);
                services.insertAssignment(p);
                created.put(p, w);
            }
        }
        if (created.isEmpty() && alreadyProposed.isEmpty()) {
            throw new com.somoscuidadores.pv.scheduling.domain.exception.NoWorkersAvailableException();
        }
        if (s.status() != ServiceStatus.OFERTADO) {
            services.update(next, s.version());
        }
        record(actor, "SERVICIO_PUBLICADO", serviceId, Changes.fields("trabajadoresAvisados", created.size(),
            "descartadosPorAgenda", all.size() - created.size() - alreadyProposed.size()));
        notices.available(s, created);
        return get(serviceId);
    }

    @Override
    @Transactional
    public ServiceDetail unassign(UUID serviceId, String reason, Actor actor) {
        CareService s = lock(serviceId);
        Instant now = clock.instant();
        String why = Fields.optional(reason, "El motivo", 500);
        if (s.status() == ServiceStatus.ASIGNADO) {
            requireNotStarted(serviceId);
            Assignment active = activeAssignment(serviceId);
            services.updateAssignment(active.annul(now));
            services.update(s.unassigned(), s.version());
            record(actor, "SERVICIO_DESASIGNADO", serviceId, Changes.fields("trabajador",
                workerName(active.workerId()), "motivo", why));
            notices.removed(s, List.of(active), false);
        } else if (s.status() == ServiceStatus.OFERTADO) {
            List<Assignment> open = openProposals(serviceId);
            for (Assignment p : open) {
                services.updateAssignment(p.withdraw(now));
            }
            services.update(s.noOpenProposals(), s.version());
            record(actor, "PROPUESTAS_RETIRADAS", serviceId, Changes.fields("motivo", why));
            notices.withdrawn(s, open);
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
        requireNotStarted(serviceId);
        List<Assignment> open = services.assignmentsOf(serviceId).stream().filter(Assignment::isOpen).toList();
        for (Assignment a : open) {
            services.updateAssignment(a.annul(now));
        }
        services.update(cancelled, s.version());
        record(actor, "SERVICIO_CANCELADO", serviceId, Changes.fields("motivo", cancelled.cancelReason()));
        notices.removed(s, open, true);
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
        requireFree(me, s);
        services.updateAssignment(current.accept(note, now));
        List<Assignment> withdrawn = new java.util.ArrayList<>();
        for (Assignment other : openProposals(s.id())) {
            if (!other.id().equals(current.id())) {
                services.updateAssignment(other.withdraw(now));
                withdrawn.add(other);
            }
        }
        services.update(s.assigned(), s.version());
        record(actor, "PROPUESTA_ACEPTADA", s.id(), Changes.fields("trabajador", me.fullName()));
        notices.accepted(s, current, me, now, withdrawn);
        return services.agendaOf(me.id(), s.schedule().start(), s.schedule().end()).stream()
            .filter(i -> i.serviceId().equals(s.id())).findFirst().orElseThrow();
    }

    @Override
    @Transactional
    public void giveUp(UUID serviceId, String reason, Actor actor) {
        WorkerInfo me = me(actor);
        CareService s = lock(serviceId);
        // Un servicio que no es suyo se trata como inexistente (404)
        Assignment mine = services.assignmentsOf(serviceId).stream()
            .filter(a -> a.status() == AssignmentStatus.ACTIVA && a.workerId().equals(me.id()))
            .findFirst().orElseThrow(ServiceNotFoundException::new);
        if (s.status() != ServiceStatus.ASIGNADO) {
            throw new ServiceStateException();
        }
        if (services.findExecution(serviceId).isPresent() || travels.find(serviceId).isPresent()) {
            throw new ServiceStartedException();
        }
        Instant now = clock.instant();
        Assignment gone = mine.giveUp(reason, now);
        services.updateAssignment(gone);
        services.update(s.unassigned(), s.version());
        record(actor, "SERVICIO_DEJADO_POR_TRABAJADOR", serviceId, Changes.fields("trabajador", me.fullName(),
            "motivo", gone.responseNote()));
        notices.gaveUp(s, gone, me);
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

    // ================================================================== servicios realizados (Fase 8)

    @Override
    @Transactional(readOnly = true)
    public List<CompletedService> completed(LocalDate from, LocalDate to, UUID workerId, UUID clientId) {
        return services.completed(from.atStartOfDay(BusinessTime.ZONE).toInstant(),
            to.plusDays(1).atStartOfDay(BusinessTime.ZONE).toInstant(), workerId, clientId, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CancelledService> cancelled(LocalDate from, LocalDate to, UUID workerId, UUID clientId) {
        return services.cancelled(from.atStartOfDay(BusinessTime.ZONE).toInstant(),
            to.plusDays(1).atStartOfDay(BusinessTime.ZONE).toInstant(), workerId, clientId);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<CompletedService> completedService(UUID serviceId) {
        return services.completed(Instant.parse("2000-01-01T00:00:00Z"), Instant.parse("2200-01-01T00:00:00Z"),
            null, null, serviceId).stream().findFirst();
    }

    // ================================================================== tipos de servicio

    @Override
    @Transactional(readOnly = true)
    public List<ServiceType> list(boolean includeInactive) {
        return services.types(includeInactive);
    }

    @Override
    @Transactional
    public ServiceType create(String name, ServiceCategory category, Actor actor) {
        ServiceType t = ServiceType.create(name, category);
        if (services.typeCodeExists(t.code())) {
            throw new ServiceTypeCodeExistsException();
        }
        services.insertType(t);
        audit.record(new AuditEvent(actor.userId(), actor.email(), "TIPO_SERVICIO_CREADO", "TIPO_SERVICIO",
            t.id().toString(), Changes.fields("nombre", t.name(), "grupo", t.category().label()), actor.ipAddress()));
        return t;
    }

    @Override
    @Transactional
    public ServiceType update(UUID id, String name, Boolean active, ServiceCategory category, Actor actor) {
        ServiceType t = services.findType(id).orElseThrow(ServiceTypeNotFoundException::new);
        ServiceType next = name == null ? t : t.withName(name);
        next = active == null ? next : next.withActive(active);
        next = category == null ? next : next.withCategory(category);
        services.updateType(next);
        audit.record(new AuditEvent(actor.userId(), actor.email(), "TIPO_SERVICIO_MODIFICADO", "TIPO_SERVICIO",
            id.toString(), Changes.diff(Changes.fields("nombre", t.name(), "activo", t.active(), "grupo", t.category().label()),
                Changes.fields("nombre", next.name(), "activo", next.active(), "grupo", next.category().label()), Set.of()), actor.ipAddress()));
        return next;
    }

    // ================================================================== conflictos (Fase 6)

    @Override
    @Transactional(readOnly = true)
    public List<CandidateView> candidates(UUID serviceId, String text) {
        CareService s = load(serviceId);
        List<WorkerInfo> found = workers.searchActive(text, 20);
        Map<UUID, List<Conflict>> conflicts = conflictsFor(found.stream().map(WorkerInfo::id).toList(), s);
        return found.stream()
            .map(w -> new CandidateView(w.id(), w.fullName(), w.phone(), w.hasAccess(), conflicts.get(w.id())))
            .sorted(java.util.Comparator.comparing((CandidateView c) -> ScheduleConflicts.blocks(c.conflicts()))
                .thenComparing(c -> !c.conflicts().isEmpty()))
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConflictView> conflicts(LocalDate from, LocalDate to) {
        LocalDate f = from == null ? LocalDate.now(clock) : from;
        LocalDate t = to == null || to.isBefore(f) ? f.plusDays(30) : to;
        Instant rangeStart = f.atStartOfDay(BusinessTime.ZONE).toInstant();
        Instant rangeEnd = t.plusDays(1).atStartOfDay(BusinessTime.ZONE).toInstant();
        List<ServiceRepository.AssignedService> assigned = services.assignedBetween(rangeStart, rangeEnd);
        Set<UUID> workerIds = assigned.stream().map(ServiceRepository.AssignedService::workerId)
            .collect(java.util.stream.Collectors.toSet());
        Map<UUID, WorkerInfo> names = workers.findAll(workerIds);
        Map<UUID, List<AbsencePeriod>> absences = workers.blockingAbsences(workerIds, f.minusDays(1), t.plusDays(1));
        Map<UUID, List<BusySlot>> busy = services.busySlots(workerIds, rangeStart.minus(Duration.ofDays(1)),
            rangeEnd.plus(Duration.ofDays(1)), null);
        TravelTime times = travelTimes();
        List<ConflictView> out = new java.util.ArrayList<>();
        for (ServiceRepository.AssignedService a : assigned) {
            List<BusySlot> others = busy.getOrDefault(a.workerId(), List.of()).stream()
                .filter(b -> !b.serviceId().equals(a.serviceId())).toList();
            List<Conflict> found = ScheduleConflicts.evaluate(new Candidate(a.start(), a.end(), a.address()), others,
                absenceSpans(absences.get(a.workerId())), List.of(), times);
            List<String> reasons = found.stream().filter(Conflict::blocking).map(Conflict::message).toList();
            if (!reasons.isEmpty()) {
                WorkerInfo w = names.get(a.workerId());
                out.add(new ConflictView(a.serviceId(), a.start(), a.end(), a.typeName(), a.recipientName(),
                    a.workerId(), w == null ? "(desconocido)" : w.fullName(), reasons));
            }
        }
        return out;
    }

    // ================================================================== días de un periodo (CarePeriodService)
    // Sin avisos por cada día: el periodo avisa una sola vez al trabajador.

    /** Crea el servicio de un día de un periodo de asistencia (en el lugar del periodo). */
    CareService createPeriodDay(com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase.RecipientInfo r,
                                ServiceType type, ServiceSchedule schedule, String place, String notes, Actor actor) {
        CareService s = CareService.create(r.id(), r.clientId(), type.id(), schedule, place, notes, null,
            actor.userId(), clock.instant());
        services.insert(s);
        record(actor, "SERVICIO_CREADO", s.id(), Changes.fields("personaAtendida", r.fullName(),
            "tipo", type.name(), "inicio", s.schedule().start().toString(), "fin", s.schedule().end().toString(),
            "origen", "periodo de asistencia hospitalaria"));
        return s;
    }

    ServiceType periodType(UUID typeId) {
        return activeType(typeId);
    }

    WorkerInfo periodWorker(UUID workerId) {
        return assignableWorker(workerId);
    }

    /** Datos del trabajador (aunque ya no esté activo), para avisarle. */
    WorkerInfo periodWorkerInfo(UUID workerId) {
        return workers.findAll(List.of(workerId)).get(workerId);
    }

    String typeName(UUID typeId) {
        return services.findType(typeId).map(ServiceType::name).orElse("");
    }

    /** Motivos que impiden a ese trabajador hacer el servicio (bloquea su agenda hasta el final de la transacción). */
    List<String> blockingConflicts(WorkerInfo w, UUID serviceId) {
        services.lockWorkerSchedule(w.id());
        return conflictsFor(List.of(w.id()), load(serviceId)).get(w.id()).stream()
            .filter(Conflict::blocking).map(Conflict::message).toList();
    }

    /** Asigna directamente un día pendiente (retira las propuestas abiertas). */
    void assignPeriodDay(UUID serviceId, WorkerInfo w, Actor actor) {
        CareService s = lock(serviceId);
        CareService next = s.assigned();
        Instant now = clock.instant();
        for (Assignment open : openProposals(serviceId)) {
            services.updateAssignment(open.withdraw(now));
        }
        services.insertAssignment(Assignment.direct(serviceId, w.id(), actor.userId(), now));
        services.update(next, s.version());
        record(actor, "SERVICIO_ASIGNADO", serviceId, Changes.fields("trabajador", w.fullName(), "modo", "PERIODO"));
    }

    /** Un día ya empezado (horas o desplazamiento registrados) no se toca. */
    boolean periodDayStarted(UUID serviceId) {
        return services.findExecution(serviceId).isPresent() || travels.find(serviceId).isPresent();
    }

    /** Quita al trabajador de un día que no ha empezado. @return false si no estaba asignado o ya empezó */
    boolean unassignPeriodDay(UUID serviceId, String reason, Actor actor) {
        CareService s = lock(serviceId);
        if (s.status() != ServiceStatus.ASIGNADO || periodDayStarted(serviceId)) {
            return false;
        }
        Assignment active = activeAssignment(serviceId);
        services.updateAssignment(active.annul(clock.instant()));
        services.update(s.unassigned(), s.version());
        record(actor, "SERVICIO_DESASIGNADO", serviceId, Changes.fields("trabajador", workerName(active.workerId()),
            "motivo", reason));
        notices.dayWithdrawn(serviceId);
        return true;
    }

    /** Cancela un día que no ha empezado. @return false si ya empezó, se realizó o estaba cancelado */
    boolean cancelPeriodDay(UUID serviceId, String reason, Actor actor) {
        CareService s = lock(serviceId);
        if (s.status() == ServiceStatus.CANCELADO || s.status() == ServiceStatus.REALIZADO
            || periodDayStarted(serviceId)) {
            return false;
        }
        Instant now = clock.instant();
        CareService cancelled = s.cancel(reason, now);
        for (Assignment a : services.assignmentsOf(serviceId).stream().filter(Assignment::isOpen).toList()) {
            services.updateAssignment(a.annul(now));
        }
        services.update(cancelled, s.version());
        record(actor, "SERVICIO_CANCELADO", serviceId, Changes.fields("motivo", cancelled.cancelReason()));
        notices.dayWithdrawn(serviceId);
        return true;
    }

    /** Bloquea la agenda del trabajador y comprueba que puede hacer el servicio; si no, 409 con los motivos. */
    private void requireFree(WorkerInfo w, CareService s) {
        services.lockWorkerSchedule(w.id());
        List<Conflict> conflicts = conflictsFor(List.of(w.id()), s).get(w.id());
        if (ScheduleConflicts.blocks(conflicts)) {
            throw conflictError(w, conflicts);
        }
    }

    private static ScheduleConflictException conflictError(WorkerInfo w, List<Conflict> conflicts) {
        return new ScheduleConflictException(w.fullName(),
            conflicts.stream().filter(Conflict::blocking).map(Conflict::message).toList());
    }

    /** Conflictos de cada trabajador con el servicio (sin contar el propio servicio entre sus ocupaciones). */
    private Map<UUID, List<Conflict>> conflictsFor(List<UUID> workerIds, CareService s) {
        Instant start = s.schedule().start();
        Instant end = s.schedule().end();
        Map<UUID, List<BusySlot>> busy = services.busySlots(workerIds, start.minus(lookaround), end.plus(lookaround),
            s.id());
        LocalDate firstDay = start.atZone(BusinessTime.ZONE).toLocalDate();
        LocalDate lastDay = end.atZone(BusinessTime.ZONE).toLocalDate();
        Map<UUID, List<AbsencePeriod>> absences = workers.blockingAbsences(workerIds, firstDay, lastDay);
        Map<UUID, List<AvailabilitySlot>> availability = workers.availability(workerIds);
        Candidate candidate = new Candidate(start, end, s.address());
        TravelTime times = travelTimes();
        Map<UUID, List<Conflict>> out = new java.util.HashMap<>();
        for (UUID id : workerIds) {
            List<WeeklySlot> week = availability.getOrDefault(id, List.of()).stream()
                .map(a -> new WeeklySlot(a.dayOfWeek(), a.start(), a.end())).toList();
            out.put(id, ScheduleConflicts.evaluate(candidate, busy.getOrDefault(id, List.of()),
                absenceSpans(absences.get(id)), week, times));
        }
        return out;
    }

    /**
     * Tiempo de trayecto entre direcciones: ruta real + margen si el proveedor de mapas responde; si no, el margen
     * fijo. Se memoriza durante la operación para no repetir la misma consulta al proveedor.
     */
    private TravelTime travelTimes() {
        Map<String, Duration> memo = new java.util.HashMap<>();
        return (from, to) -> memo.computeIfAbsent(from + "\n" + to, k -> travel.travelTime(from, to)
            .map(d -> d.plus(travelSlack)).orElse(travelBuffer));
    }

    /** Con horas reales registradas (aunque sea solo la entrada) el horario y la asignación ya no se tocan. */
    private void requireNotStarted(UUID serviceId) {
        if (services.findExecution(serviceId).isPresent()) {
            throw new ServiceStartedException();
        }
    }

    private static List<AbsenceSpan> absenceSpans(List<AbsencePeriod> periods) {
        if (periods == null) {
            return List.of();
        }
        return periods.stream().map(p -> new AbsenceSpan(p.startDate(), p.endDate(), absenceLabel(p),
            p.status() == AbsenceStatus.SOLICITADA)).toList();
    }

    private static String absenceLabel(AbsencePeriod p) {
        return switch (p.type()) {
            case VACACIONES -> "vacaciones";
            case BAJA_MEDICA -> "baja médica";
            case ASUNTOS_PROPIOS -> "asuntos propios";
            case OTRA -> "otra";
        };
    }

    private WorkerInfo workerInfo(UUID workerId) {
        return workers.find(workerId).orElseThrow(WorkerNotAssignableException::new);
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
        ServiceCategory category = services.findType(s.serviceTypeId()).map(ServiceType::category)
            .orElse(ServiceCategory.OTRO);
        return new ServiceDetail(s, typeName, category,
            new RecipientView(r.id(), r.fullName(), r.clientId(), r.clientName(), r.phone(), r.careNotes()),
            assignments.stream().map(a -> new AssignmentView(a,
                names.containsKey(a.workerId()) ? names.get(a.workerId()).fullName() : "(desconocido)")).toList(),
            services.findExecution(s.id()).orElse(null), travels.find(s.id()).orElse(null));
    }

    private static Map<String, Object> auditFields(CareService s, String typeName) {
        return Changes.fields("tipo", typeName, "inicio", s.schedule().start().toString(),
            "fin", s.schedule().end().toString(), "instrucciones", s.instructions(), "destino", s.destination());
    }

    private void record(Actor actor, String action, UUID serviceId, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, ENTITY, serviceId.toString(), changes,
            actor.ipAddress()));
    }
}
