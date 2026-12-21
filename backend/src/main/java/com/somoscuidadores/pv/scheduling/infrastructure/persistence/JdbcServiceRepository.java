package com.somoscuidadores.pv.scheduling.infrastructure.persistence;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceSummary;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase.AgendaItem;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentSource;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentStatus;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ExecutionSource;
import com.somoscuidadores.pv.scheduling.domain.model.ScheduleConflicts.BusySlot;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceExecution;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceSchedule;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceStatus;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.infrastructure.persistence.SqlSearch;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Persistencia de servicios. Las consultas de LECTURA (listados y agenda) unen tablas de otros módulos para
 * mostrar nombres sin N+1 consultas; las ESCRITURAS solo tocan tablas propias y las reglas se comprueban
 * a través de los puertos de entrada de clients y workers.
 */
@Repository
class JdbcServiceRepository implements ServiceRepository {

    private static final String SERVICE_COLUMNS = "id, care_recipient_id, client_id, service_type_id, scheduled_start, "
        + "scheduled_end, end_open, address, instructions, destination, status, cancel_reason, cancelled_at, created_by, created_at, "
        + "version";
    private static final String ASSIGNMENT_COLUMNS = "id, service_id, worker_id, source, status, response_note, "
        + "responded_at, created_by, created_at, closed_at";

    private final JdbcClient jdbc;

    JdbcServiceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ================================================================== servicios

    @Override
    public PageResult<ServiceSummary> search(ServiceQuery q, PageQuery page, Instant now) {
        String where = """
            where (cast(:fromTs as timestamptz) is null or s.scheduled_end > :fromTs)
              and (cast(:toTs as timestamptz) is null or s.scheduled_start < :toTs)
              and (cast(:status as varchar) is null or s.status = :status)
              and (cast(:client as uuid) is null or s.client_id = :client)
              and (cast(:worker as uuid) is null or a.worker_id = :worker
                   or exists (select 1 from service_assignment p
                              where p.service_id = s.id and p.worker_id = :worker and p.status = 'PROPUESTA'))
              and (cast(:q as varchar) is null or unaccent_lower(r.full_name) like :q
                   or unaccent_lower(c.full_name) like :q or unaccent_lower(coalesce(w.full_name, '')) like :q)
              and (cast(:phase as varchar) is null
                   or (:phase = 'PENDIENTE_INICIO' and s.status = 'ASIGNADO' and e.service_id is null
                       and s.scheduled_end > :now)
                   or (:phase = 'EN_CURSO' and s.status = 'ASIGNADO' and e.actual_start is not null
                       and e.actual_end is null and s.scheduled_end > :now)
                   or (:phase = 'FINALIZADO' and s.status = 'REALIZADO')
                   or (:phase = 'SIN_FINALIZAR' and s.status = 'ASIGNADO' and s.scheduled_end <= :now))
            """;
        String from = """
            from service s
            join service_type t on t.id = s.service_type_id
            join care_recipient r on r.id = s.care_recipient_id
            join client c on c.id = s.client_id
            left join service_assignment a on a.service_id = s.id and a.status = 'ACTIVA'
            left join worker w on w.id = a.worker_id
            left join service_execution e on e.service_id = s.id
            """;
        OffsetDateTime fromTs = q.from() == null ? null : odt(q.from().atStartOfDay(BusinessTime.ZONE).toInstant());
        OffsetDateTime toTs = q.to() == null ? null : odt(q.to().plusDays(1).atStartOfDay(BusinessTime.ZONE).toInstant());
        String status = q.status() == null ? null : q.status().name();
        String text = SqlSearch.likePattern(q.text());
        String phase = q.phase() == null ? null : q.phase().name();

        long total = jdbc.sql("select count(*) " + from + where)
            .param("fromTs", fromTs).param("toTs", toTs).param("status", status).param("client", q.clientId())
            .param("worker", q.workerId()).param("q", text).param("phase", phase).param("now", odt(now))
            .query(Long.class).single();
        List<ServiceSummary> rows = jdbc.sql("""
                select s.id, s.scheduled_start, s.scheduled_end, s.end_open, s.status, t.name as type_name, s.care_recipient_id,
                       r.full_name as recipient_name, c.full_name as client_name, s.address, a.worker_id,
                       w.full_name as worker_name,
                       (select count(*) from service_assignment p where p.service_id = s.id and p.status = 'PROPUESTA')
                           as open_proposals,
                       e.actual_start, e.actual_end, e.end_synced_at is not null as ended_offline,
                       (s.status = 'ASIGNADO' and s.scheduled_end <= :now) as overdue
                """ + from + where + " order by s.scheduled_start, s.id limit :limit offset :offset")
            .param("fromTs", fromTs).param("toTs", toTs).param("status", status).param("client", q.clientId())
            .param("worker", q.workerId()).param("q", text).param("phase", phase).param("now", odt(now))
            .param("limit", page.size()).param("offset", page.offset())
            .query((rs, n) -> new ServiceSummary(rs.getObject("id", UUID.class), instant(rs, "scheduled_start"),
                instant(rs, "scheduled_end"), ServiceStatus.valueOf(rs.getString("status")), rs.getString("type_name"),
                rs.getObject("care_recipient_id", UUID.class), rs.getString("recipient_name"),
                rs.getString("client_name"), rs.getString("address"), rs.getObject("worker_id", UUID.class),
                rs.getString("worker_name"), rs.getInt("open_proposals"), instant(rs, "actual_start"),
                instant(rs, "actual_end"), minutes(instant(rs, "actual_start"), instant(rs, "actual_end")),
                rs.getBoolean("ended_offline"), rs.getBoolean("overdue"), rs.getBoolean("end_open")))
            .list();
        return PageResult.of(rows, page, total);
    }

    @Override
    public Optional<CareService> findById(UUID id) {
        return jdbc.sql("select " + SERVICE_COLUMNS + " from service where id = :id")
            .param("id", id).query(JdbcServiceRepository::service).optional();
    }

    @Override
    public Optional<CareService> lockById(UUID id) {
        return jdbc.sql("select " + SERVICE_COLUMNS + " from service where id = :id for update")
            .param("id", id).query(JdbcServiceRepository::service).optional();
    }

    @Override
    public void insert(CareService s) {
        jdbc.sql("""
                insert into service (id, care_recipient_id, client_id, service_type_id, scheduled_start, scheduled_end,
                                     end_open, address, instructions, destination, status, created_by, created_at, updated_at,
                                     version)
                values (:id, :recipient, :client, :type, :start, :end, :endOpen, :address, :instructions, :destination,
                        :status, :by,
                        :at, :at, 0)
                """)
            .param("endOpen", s.schedule().endOpen())
            .param("id", s.id()).param("recipient", s.careRecipientId()).param("client", s.clientId())
            .param("type", s.serviceTypeId()).param("start", odt(s.schedule().start()))
            .param("end", odt(s.schedule().end())).param("address", s.address())
            .param("instructions", s.instructions()).param("destination", s.destination())
            .param("status", s.status().name())
            .param("by", s.createdBy()).param("at", odt(s.createdAt()))
            .update();
    }

    @Override
    public void update(CareService s, long expectedVersion) {
        int n = jdbc.sql("""
                update service set service_type_id = :type, scheduled_start = :start, scheduled_end = :end,
                       end_open = :endOpen,
                       instructions = :instructions, destination = :destination, status = :status,
                       cancel_reason = :reason,
                       cancelled_at = :cancelledAt, updated_at = now(), version = version + 1
                where id = :id and version = :version
                """)
            .param("id", s.id()).param("version", expectedVersion).param("type", s.serviceTypeId())
            .param("start", odt(s.schedule().start())).param("end", odt(s.schedule().end()))
            .param("endOpen", s.schedule().endOpen())
            .param("instructions", s.instructions()).param("destination", s.destination())
            .param("status", s.status().name())
            .param("reason", s.cancelReason()).param("cancelledAt", odt(s.cancelledAt()))
            .update();
        if (n != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
        jdbc.sql("update service_assignment set service_range = tstzrange(:start, :end, '[)') where service_id = :id")
            .param("id", s.id()).param("start", odt(s.schedule().start())).param("end", odt(s.schedule().end()))
            .update();
    }

    // ================================================================== conflictos

    @Override
    public void lockWorkerSchedule(UUID workerId) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:w, 0))").param("w", workerId.toString())
            .query((rs, n) -> 1).list();
    }

    @Override
    public java.util.Map<UUID, List<BusySlot>> busySlots(java.util.Collection<UUID> workerIds, Instant from,
                                                        Instant to, UUID excludeServiceId) {
        java.util.Map<UUID, List<BusySlot>> out = new java.util.HashMap<>();
        if (workerIds.isEmpty()) {
            return out;
        }
        jdbc.sql("""
                select a.worker_id, s.id, s.scheduled_start, s.scheduled_end, s.address, r.full_name, t.name
                from service_assignment a
                join service s on s.id = a.service_id
                join care_recipient r on r.id = s.care_recipient_id
                join service_type t on t.id = s.service_type_id
                where a.worker_id in (:ids) and a.status = 'ACTIVA' and s.status in ('ASIGNADO', 'REALIZADO')
                  and s.scheduled_end > :from and s.scheduled_start < :to
                  and (cast(:ex as uuid) is null or s.id <> :ex)
                """)
            .param("ids", List.copyOf(workerIds)).param("from", odt(from)).param("to", odt(to))
            .param("ex", excludeServiceId)
            .query((rs, n) -> {
                out.computeIfAbsent(rs.getObject("worker_id", UUID.class), k -> new java.util.ArrayList<>())
                    .add(new BusySlot(rs.getObject("id", UUID.class), instant(rs, "scheduled_start"),
                        instant(rs, "scheduled_end"), rs.getString("address"),
                        rs.getString("name") + ", " + rs.getString("full_name")));
                return 1;
            })
            .list();
        return out;
    }

    @Override
    public List<AssignedService> assignedBetween(Instant from, Instant to) {
        return jdbc.sql("""
                select s.id, a.worker_id, s.scheduled_start, s.scheduled_end, s.address, r.full_name, t.name,
                       t.category, s.destination, s.instructions, c.full_name as client_name, r.phone
                from service s
                join client c on c.id = s.client_id
                join service_assignment a on a.service_id = s.id and a.status = 'ACTIVA'
                join care_recipient r on r.id = s.care_recipient_id
                join service_type t on t.id = s.service_type_id
                where s.status = 'ASIGNADO' and s.scheduled_end > :from and s.scheduled_start < :to
                  and (s.care_period_id is null
                       or s.period_day = (select p.start_date from care_period p where p.id = s.care_period_id))
                order by s.scheduled_start
                """)
            .param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> new AssignedService(rs.getObject("id", UUID.class), rs.getObject("worker_id", UUID.class),
                instant(rs, "scheduled_start"), instant(rs, "scheduled_end"), rs.getString("address"),
                rs.getString("full_name"), rs.getString("name"), ServiceCategory.valueOf(rs.getString("category")),
                rs.getString("destination"), rs.getString("instructions"), rs.getString("client_name"),
                rs.getString("phone")))
            .list();
    }

    @Override
    public List<UpcomingTransfer> upcomingTransfers(Instant from, Instant to) {
        // La clave del recordatorio es la de ServiceNotices.reminderKey: servicio, trabajador e inicio (ISO, UTC)
        return jdbc.sql("""
                select s.id, s.scheduled_start, t.name as type_name, r.full_name as recipient_name,
                       c.full_name as client_name, s.address, s.destination, a.worker_id, w.full_name as worker_name,
                       (select n.created_at from notification n
                        where n.kind = 'SERVICIO_RECORDATORIO' and n.service_id = s.id
                          and n.dedupe_key = 'RECORDATORIO:' || s.id || ':' || a.worker_id || ':'
                              || to_char(s.scheduled_start at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
                        order by n.created_at limit 1) as sent_at
                from service s
                join service_type t on t.id = s.service_type_id and t.category = 'TRASLADO'
                join care_recipient r on r.id = s.care_recipient_id
                join client c on c.id = s.client_id
                left join service_assignment a on a.service_id = s.id and a.status = 'ACTIVA'
                left join worker w on w.id = a.worker_id
                where s.status in ('PENDIENTE', 'OFERTADO', 'ASIGNADO')
                  and s.scheduled_start >= :from and s.scheduled_start < :to
                order by s.scheduled_start
                """)
            .param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> new UpcomingTransfer(rs.getObject("id", UUID.class), instant(rs, "scheduled_start"),
                rs.getString("type_name"), rs.getString("recipient_name"), rs.getString("client_name"),
                rs.getString("address"), rs.getString("destination"), rs.getObject("worker_id", UUID.class),
                rs.getString("worker_name"), instant(rs, "sent_at")))
            .list();
    }

    // ================================================================== asignaciones

    @Override
    public List<Assignment> assignmentsOf(UUID serviceId) {
        return jdbc.sql("select " + ASSIGNMENT_COLUMNS + " from service_assignment where service_id = :s order by created_at, id")
            .param("s", serviceId).query(JdbcServiceRepository::assignment).list();
    }

    @Override
    public Optional<Assignment> findAssignment(UUID assignmentId) {
        return jdbc.sql("select " + ASSIGNMENT_COLUMNS + " from service_assignment where id = :id")
            .param("id", assignmentId).query(JdbcServiceRepository::assignment).optional();
    }

    @Override
    public void insertAssignment(Assignment a) {
        jdbc.sql("""
                insert into service_assignment (id, service_id, worker_id, source, status, created_by, created_at,
                                                service_range)
                values (:id, :service, :worker, :source, :status, :by, :at,
                        (select tstzrange(scheduled_start, scheduled_end, '[)') from service where id = :service))
                """)
            .param("id", a.id()).param("service", a.serviceId()).param("worker", a.workerId())
            .param("source", a.source().name()).param("status", a.status().name())
            .param("by", a.createdBy()).param("at", odt(a.createdAt()))
            .update();
    }

    @Override
    public void updateAssignment(Assignment a) {
        jdbc.sql("""
                update service_assignment set status = :status, response_note = :note, responded_at = :responded,
                       closed_at = :closed
                where id = :id
                """)
            .param("id", a.id()).param("status", a.status().name()).param("note", a.responseNote())
            .param("responded", odt(a.respondedAt())).param("closed", odt(a.closedAt()))
            .update();
    }

    @Override
    public List<AgendaItem> agendaOf(UUID workerId, Instant from, Instant to) {
        return jdbc.sql("""
                select s.id as service_id, a.id as assignment_id, s.scheduled_start, s.scheduled_end, s.end_open,
                       t.name as type_name, t.category, s.destination, r.full_name as recipient_name, s.address, r.phone,
                       s.instructions,
                       r.care_notes, s.status, e.actual_start, e.actual_end, tr.started_at as travel_started_at,
                       tr.arrived_at as travel_arrived_at
                from service_assignment a
                join service s on s.id = a.service_id
                join service_type t on t.id = s.service_type_id
                join care_recipient r on r.id = s.care_recipient_id
                left join service_execution e on e.service_id = s.id
                left join service_travel tr on tr.service_id = s.id
                where a.worker_id = :w and a.status = 'ACTIVA' and s.status in ('ASIGNADO', 'REALIZADO')
                  and s.scheduled_end > :from and s.scheduled_start < :to
                order by s.scheduled_start
                """)
            .param("w", workerId).param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> agendaItem(rs, rs.getString("care_notes")))
            .list();
    }

    @Override
    public List<AgendaItem> offersOf(UUID workerId, Instant now) {
        return jdbc.sql("""
                select s.id as service_id, a.id as assignment_id, s.scheduled_start, s.scheduled_end, s.end_open,
                       t.name as type_name, t.category, s.destination, r.full_name as recipient_name, s.address,
                       null as phone, s.instructions,
                       s.status, null::timestamptz as actual_start, null::timestamptz as actual_end,
                       null::timestamptz as travel_started_at, null::timestamptz as travel_arrived_at
                from service_assignment a
                join service s on s.id = a.service_id
                join service_type t on t.id = s.service_type_id
                join care_recipient r on r.id = s.care_recipient_id
                where a.worker_id = :w and a.status = 'PROPUESTA' and s.status = 'OFERTADO'
                  and s.scheduled_start > :now
                order by s.scheduled_start
                """)
            .param("w", workerId).param("now", odt(now))
            .query((rs, n) -> agendaItem(rs, null)) // sin notas de salud hasta que lo tenga asignado
            .list();
    }

    // ================================================================== horas reales

    private static final String EXECUTION_COLUMNS = "service_id, assignment_id, worker_id, actual_start, actual_end, "
        + "start_source, end_source, note, start_synced_at, end_synced_at, version";

    @Override
    public Optional<ServiceExecution> findExecution(UUID serviceId) {
        return jdbc.sql("select " + EXECUTION_COLUMNS + " from service_execution where service_id = :s")
            .param("s", serviceId)
            .query((rs, n) -> new ServiceExecution(rs.getObject("service_id", UUID.class),
                rs.getObject("assignment_id", UUID.class), rs.getObject("worker_id", UUID.class),
                instant(rs, "actual_start"), instant(rs, "actual_end"),
                ExecutionSource.valueOf(rs.getString("start_source")),
                rs.getString("end_source") == null ? null : ExecutionSource.valueOf(rs.getString("end_source")),
                rs.getString("note"), instant(rs, "start_synced_at"), instant(rs, "end_synced_at"),
                rs.getLong("version")))
            .optional();
    }

    @Override
    public void insertExecution(ServiceExecution e) {
        jdbc.sql("""
                insert into service_execution (service_id, assignment_id, worker_id, actual_start, actual_end,
                                               start_source, end_source, note, start_synced_at, end_synced_at, version)
                values (:s, :a, :w, :start, :end, :startSource, :endSource, :note, :startSynced, :endSynced, 0)
                """)
            .param("startSynced", odt(e.startSyncedAt())).param("endSynced", odt(e.endSyncedAt()))
            .param("s", e.serviceId()).param("a", e.assignmentId()).param("w", e.workerId())
            .param("start", odt(e.actualStart())).param("end", odt(e.actualEnd()))
            .param("startSource", e.startSource().name())
            .param("endSource", e.endSource() == null ? null : e.endSource().name()).param("note", e.note())
            .update();
    }

    @Override
    public void updateExecution(ServiceExecution e, long expectedVersion) {
        int n = jdbc.sql("""
                update service_execution set actual_start = :start, actual_end = :end, start_source = :startSource,
                       end_source = :endSource, note = :note, start_synced_at = :startSynced,
                       end_synced_at = :endSynced, updated_at = now(), version = version + 1
                where service_id = :s and version = :version
                """)
            .param("startSynced", odt(e.startSyncedAt())).param("endSynced", odt(e.endSyncedAt()))
            .param("s", e.serviceId()).param("version", expectedVersion)
            .param("start", odt(e.actualStart())).param("end", odt(e.actualEnd()))
            .param("startSource", e.startSource().name())
            .param("endSource", e.endSource() == null ? null : e.endSource().name()).param("note", e.note())
            .update();
        if (n != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    @Override
    public Optional<PreviousService> previousService(UUID workerId, UUID serviceId, Instant dayStart, Instant start) {
        return jdbc.sql("""
                select s.id, s.address
                from service_assignment a
                join service s on s.id = a.service_id
                where a.worker_id = :w and a.status = 'ACTIVA' and s.status in ('ASIGNADO', 'REALIZADO')
                  and s.id <> :s and s.scheduled_end > :dayStart and s.scheduled_end <= :start
                order by s.scheduled_end desc, s.id
                limit 1
                """)
            .param("w", workerId).param("s", serviceId).param("dayStart", odt(dayStart)).param("start", odt(start))
            .query((rs, n) -> new PreviousService(rs.getObject("id", UUID.class), rs.getString("address")))
            .optional();
    }

    @Override
    public List<com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService>
            completed(Instant from, Instant to, UUID workerId, UUID clientId, UUID serviceId) {
        return jdbc.sql("""
                select s.id, a.id as assignment_id, a.worker_id, s.client_id, s.service_type_id, t.name as type_name,
                       t.category,
                       r.full_name as recipient_name, w.full_name as worker_name, c.full_name as client_name,
                       s.scheduled_start, s.scheduled_end, e.actual_start, e.actual_end, s.care_recipient_id,
                       s.address
                from service s
                join service_assignment a on a.service_id = s.id and a.status = 'ACTIVA'
                join service_execution e on e.service_id = s.id and e.actual_end is not null
                join service_type t on t.id = s.service_type_id
                join care_recipient r on r.id = s.care_recipient_id
                join worker w on w.id = a.worker_id
                join client c on c.id = s.client_id
                where s.status = 'REALIZADO' and s.scheduled_start >= :from and s.scheduled_start < :to
                  and (cast(:service as uuid) is null or s.id = :service)
                  and (cast(:worker as uuid) is null or a.worker_id = :worker)
                  and (cast(:client as uuid) is null or s.client_id = :client)
                order by s.scheduled_start, s.id
                """)
            .param("from", odt(from)).param("to", odt(to)).param("worker", workerId).param("client", clientId)
            .param("service", serviceId)
            .query((rs, n) -> new com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery
                .CompletedService(rs.getObject("id", UUID.class), rs.getObject("assignment_id", UUID.class),
                rs.getObject("worker_id", UUID.class), rs.getObject("client_id", UUID.class),
                rs.getObject("service_type_id", UUID.class), ServiceCategory.valueOf(rs.getString("category")),
                rs.getString("type_name"), rs.getString("recipient_name"), rs.getString("worker_name"), rs.getString("client_name"),
                instant(rs, "scheduled_start"),
                instant(rs, "scheduled_end"), instant(rs, "actual_start"), instant(rs, "actual_end"),
                rs.getObject("care_recipient_id", UUID.class), rs.getString("address")))
            .list();
    }

    @Override
    public List<com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CancelledService>
            cancelled(Instant from, Instant to, UUID workerId, UUID clientId) {
        // El trabajador es el de la última asignación anulada al cancelar (o activa, por si acaso)
        return jdbc.sql("""
                select s.id, s.client_id, c.full_name as client_name, s.service_type_id, t.category,
                       t.name as type_name, r.full_name as recipient_name, a.worker_id, w.full_name as worker_name,
                       s.scheduled_start
                from service s
                join service_type t on t.id = s.service_type_id
                join care_recipient r on r.id = s.care_recipient_id
                join client c on c.id = s.client_id
                left join lateral (
                    select x.worker_id from service_assignment x
                    where x.service_id = s.id and x.status in ('ANULADA', 'ACTIVA')
                    order by x.closed_at desc nulls first, x.created_at desc limit 1) a on true
                left join worker w on w.id = a.worker_id
                where s.status = 'CANCELADO' and s.scheduled_start >= :from and s.scheduled_start < :to
                  and (cast(:worker as uuid) is null or a.worker_id = :worker)
                  and (cast(:client as uuid) is null or s.client_id = :client)
                order by s.scheduled_start, s.id
                """)
            .param("from", odt(from)).param("to", odt(to)).param("worker", workerId).param("client", clientId)
            .query((rs, n) -> new com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery
                .CancelledService(rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class),
                rs.getString("client_name"), rs.getObject("service_type_id", UUID.class),
                ServiceCategory.valueOf(rs.getString("category")), rs.getString("type_name"),
                rs.getString("recipient_name"), rs.getObject("worker_id", UUID.class), rs.getString("worker_name"),
                instant(rs, "scheduled_start")))
            .list();
    }

    // ================================================================== tipos

    @Override
    public List<ServiceType> types(boolean includeInactive) {
        return jdbc.sql("select id, code, name, active, category from service_type"
                + (includeInactive ? "" : " where active") + " order by lower(name)")
            .query((rs, n) -> new ServiceType(rs.getObject("id", UUID.class), rs.getString("code"),
                rs.getString("name"), rs.getBoolean("active"), ServiceCategory.valueOf(rs.getString("category"))))
            .list();
    }

    @Override
    public Optional<ServiceType> findType(UUID id) {
        return jdbc.sql("select id, code, name, active, category from service_type where id = :id").param("id", id)
            .query((rs, n) -> new ServiceType(rs.getObject("id", UUID.class), rs.getString("code"),
                rs.getString("name"), rs.getBoolean("active"), ServiceCategory.valueOf(rs.getString("category"))))
            .optional();
    }

    @Override
    public boolean typeCodeExists(String code) {
        return jdbc.sql("select exists (select 1 from service_type where code = :c)").param("c", code)
            .query(Boolean.class).single();
    }

    @Override
    public void insertType(ServiceType t) {
        jdbc.sql("insert into service_type (id, code, name, active, category) values (:id, :code, :name, :active, :cat)")
            .param("id", t.id()).param("code", t.code()).param("name", t.name()).param("active", t.active())
            .param("cat", t.category().name())
            .update();
    }

    @Override
    public void updateType(ServiceType t) {
        jdbc.sql("update service_type set name = :name, active = :active, category = :cat where id = :id")
            .param("id", t.id()).param("name", t.name()).param("active", t.active())
            .param("cat", t.category().name())
            .update();
    }

    // ================================================================== mapeo

    /** Minutos reales (nulo si falta la entrada o la salida). */
    private static Long minutes(Instant start, Instant end) {
        return start == null || end == null ? null : java.time.Duration.between(start, end).toMinutes();
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    private static AgendaItem agendaItem(ResultSet rs, String careNotes) throws SQLException {
        return new AgendaItem(rs.getObject("service_id", UUID.class), rs.getObject("assignment_id", UUID.class),
            instant(rs, "scheduled_start"), instant(rs, "scheduled_end"), rs.getString("type_name"),
            rs.getString("recipient_name"), rs.getString("address"), rs.getString("phone"),
            rs.getString("instructions"), careNotes, ServiceStatus.valueOf(rs.getString("status")),
            instant(rs, "actual_start"), instant(rs, "actual_end"), rs.getBoolean("end_open"),
            instant(rs, "travel_started_at"), instant(rs, "travel_arrived_at"),
            ServiceCategory.valueOf(rs.getString("category")), rs.getString("destination"));
    }

    private static CareService service(ResultSet rs, int n) throws SQLException {
        return new CareService(rs.getObject("id", UUID.class), rs.getObject("care_recipient_id", UUID.class),
            rs.getObject("client_id", UUID.class), rs.getObject("service_type_id", UUID.class),
            ServiceSchedule.fromInstants(instant(rs, "scheduled_start"), instant(rs, "scheduled_end"),
                rs.getBoolean("end_open")),
            rs.getString("address"), rs.getString("instructions"), rs.getString("destination"),
            ServiceStatus.valueOf(rs.getString("status")),
            rs.getString("cancel_reason"), instant(rs, "cancelled_at"), rs.getObject("created_by", UUID.class),
            instant(rs, "created_at"), rs.getLong("version"));
    }

    private static Assignment assignment(ResultSet rs, int n) throws SQLException {
        return new Assignment(rs.getObject("id", UUID.class), rs.getObject("service_id", UUID.class),
            rs.getObject("worker_id", UUID.class), AssignmentSource.valueOf(rs.getString("source")),
            AssignmentStatus.valueOf(rs.getString("status")), rs.getString("response_note"),
            instant(rs, "responded_at"), rs.getObject("created_by", UUID.class), instant(rs, "created_at"),
            instant(rs, "closed_at"));
    }
}
