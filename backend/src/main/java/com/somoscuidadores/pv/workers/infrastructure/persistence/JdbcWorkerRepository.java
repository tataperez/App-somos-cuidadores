package com.somoscuidadores.pv.workers.infrastructure.persistence;

import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.shared.infrastructure.persistence.SqlSearch;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WorkerSummary;
import com.somoscuidadores.pv.workers.application.port.output.WorkerRepository;
import com.somoscuidadores.pv.workers.domain.model.Absence;
import com.somoscuidadores.pv.workers.domain.model.AbsenceStatus;
import com.somoscuidadores.pv.workers.domain.model.AbsenceType;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import com.somoscuidadores.pv.workers.domain.model.Qualification;
import com.somoscuidadores.pv.workers.domain.model.QualificationType;
import com.somoscuidadores.pv.workers.domain.model.Worker;
import com.somoscuidadores.pv.workers.domain.model.WorkerData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWorkerRepository implements WorkerRepository {

    private static final String WORKER_COLUMNS =
        "id, user_id, full_name, tax_id, email, phone, address, city, notes, status, created_at, version";
    private static final String ABSENCE_COLUMNS = "id, worker_id, type, start_date, end_date, status, reason, "
        + "requested_by, decided_by, decided_at, created_at, version";

    private final JdbcClient jdbc;

    JdbcWorkerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ trabajador

    @Override
    public PageResult<WorkerSummary> search(String text, RecordStatus status, PageQuery page, LocalDate today) {
        String where = """
            where (cast(:status as varchar) is null or w.status = :status)
              and (cast(:q as varchar) is null
                   or unaccent_lower(w.full_name) like :q or unaccent_lower(coalesce(w.email, '')) like :q
                   or w.tax_id like upper(:raw) or replace(coalesce(w.phone, ''), '+', '') like :raw)
            """;
        String q = SqlSearch.likePattern(text);
        String raw = text == null ? null : "%" + text.replaceAll("[\\s.+-]", "") + "%";
        String st = status == null ? null : status.name();
        long total = jdbc.sql("select count(*) from worker w " + where)
            .param("status", st).param("q", q).param("raw", raw).query(Long.class).single();
        List<WorkerSummary> rows = jdbc.sql("""
                select w.id, w.full_name, w.tax_id, w.email, w.phone, w.status, w.user_id is not null as has_access,
                       (select count(*) from worker_qualification q where q.worker_id = w.id and q.expires_on < :today)
                           as expired,
                       (select count(*) from worker_absence a where a.worker_id = w.id and a.status = 'SOLICITADA')
                           as pending
                from worker w
                """ + where + " order by lower(w.full_name), w.id limit :limit offset :offset")
            .param("status", st).param("q", q).param("raw", raw).param("today", today)
            .param("limit", page.size()).param("offset", page.offset())
            .query((rs, n) -> new WorkerSummary(rs.getObject("id", UUID.class), rs.getString("full_name"),
                rs.getString("tax_id"), rs.getString("email"), rs.getString("phone"),
                RecordStatus.valueOf(rs.getString("status")), rs.getBoolean("has_access"), rs.getInt("expired"),
                rs.getInt("pending")))
            .list();
        return PageResult.of(rows, page, total);
    }

    @Override
    public Optional<Worker> findById(UUID id) {
        return jdbc.sql("select " + WORKER_COLUMNS + " from worker where id = :id")
            .param("id", id).query(JdbcWorkerRepository::worker).optional();
    }

    @Override
    public Optional<Worker> lockById(UUID id) {
        return jdbc.sql("select " + WORKER_COLUMNS + " from worker where id = :id for update")
            .param("id", id).query(JdbcWorkerRepository::worker).optional();
    }

    @Override
    public Optional<Worker> findByUserId(UUID userId) {
        return jdbc.sql("select " + WORKER_COLUMNS + " from worker where user_id = :u")
            .param("u", userId).query(JdbcWorkerRepository::worker).optional();
    }

    @Override
    public List<Worker> findAllById(java.util.Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("select " + WORKER_COLUMNS + " from worker where id in (:ids)")
            .param("ids", List.copyOf(ids)).query(JdbcWorkerRepository::worker).list();
    }

    @Override
    public List<Worker> searchActive(String text, int limit) {
        return jdbc.sql("select " + WORKER_COLUMNS + " from worker where status = 'ACTIVO'"
                + " and (cast(:q as varchar) is null or unaccent_lower(full_name) like :q)"
                + " order by lower(full_name) limit :limit")
            .param("q", SqlSearch.likePattern(text)).param("limit", limit)
            .query(JdbcWorkerRepository::worker).list();
    }

    @Override
    public List<Absence> blockingAbsences(java.util.Collection<UUID> workerIds, LocalDate from, LocalDate to) {
        if (workerIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("select " + ABSENCE_COLUMNS + " from worker_absence where worker_id in (:ids)"
                + " and status in ('SOLICITADA', 'APROBADA') and start_date <= :to and end_date >= :from"
                + " order by start_date")
            .param("ids", List.copyOf(workerIds)).param("from", from).param("to", to)
            .query(JdbcWorkerRepository::absence).list();
    }

    @Override
    public java.util.Map<UUID, List<AvailabilitySlot>> availabilityOf(java.util.Collection<UUID> workerIds) {
        java.util.Map<UUID, List<AvailabilitySlot>> out = new java.util.HashMap<>();
        if (workerIds.isEmpty()) {
            return out;
        }
        jdbc.sql("select worker_id, day_of_week, start_time, end_time from worker_availability"
                + " where worker_id in (:ids) order by day_of_week, start_time")
            .param("ids", List.copyOf(workerIds))
            .query((rs, n) -> {
                out.computeIfAbsent(rs.getObject("worker_id", UUID.class), k -> new java.util.ArrayList<>())
                    .add(new AvailabilitySlot(DayOfWeek.of(rs.getInt("day_of_week")),
                        rs.getObject("start_time", LocalTime.class), rs.getObject("end_time", LocalTime.class)));
                return null;
            })
            .list();
        return out;
    }

    @Override
    public boolean taxIdUsedByAnother(String taxId, UUID excludeWorkerId) {
        return jdbc.sql("select exists (select 1 from worker where tax_id = :t and (cast(:ex as uuid) is null or id <> :ex))")
            .param("t", taxId).param("ex", excludeWorkerId).query(Boolean.class).single();
    }

    @Override
    public void insert(Worker w) {
        WorkerData d = w.data();
        jdbc.sql("""
                insert into worker (id, user_id, full_name, tax_id, email, phone, address, city, notes, status,
                                    created_at, updated_at, version)
                values (:id, :user, :name, :tax, :email, :phone, :addr, :city, :notes, :status, :at, :at, 0)
                """)
            .param("id", w.id()).param("user", w.userId()).param("name", d.fullName()).param("tax", d.taxId())
            .param("email", d.email()).param("phone", d.phone()).param("addr", d.address()).param("city", d.city())
            .param("notes", d.notes()).param("status", w.status().name()).param("at", Timestamp.from(w.createdAt()))
            .update();
    }

    @Override
    public void update(Worker w, long expectedVersion) {
        WorkerData d = w.data();
        int n = jdbc.sql("""
                update worker set user_id = :user, full_name = :name, tax_id = :tax, email = :email, phone = :phone,
                       address = :addr, city = :city, notes = :notes, status = :status, updated_at = now(),
                       version = version + 1
                where id = :id and version = :version
                """)
            .param("id", w.id()).param("version", expectedVersion).param("user", w.userId())
            .param("name", d.fullName()).param("tax", d.taxId()).param("email", d.email()).param("phone", d.phone())
            .param("addr", d.address()).param("city", d.city()).param("notes", d.notes())
            .param("status", w.status().name())
            .update();
        requireOne(n);
    }

    // ------------------------------------------------------------------ habilitaciones

    @Override
    public List<Qualification> qualificationsOf(UUID workerId) {
        return jdbc.sql("""
                select id, worker_id, type, description, issued_on, expires_on, created_at
                from worker_qualification where worker_id = :w order by expires_on nulls last, type
                """)
            .param("w", workerId)
            .query((rs, n) -> new Qualification(rs.getObject("id", UUID.class), rs.getObject("worker_id", UUID.class),
                QualificationType.valueOf(rs.getString("type")), rs.getString("description"),
                rs.getObject("issued_on", LocalDate.class), rs.getObject("expires_on", LocalDate.class),
                rs.getTimestamp("created_at").toInstant()))
            .list();
    }

    @Override
    public void insertQualification(Qualification q) {
        jdbc.sql("""
                insert into worker_qualification (id, worker_id, type, description, issued_on, expires_on, created_at)
                values (:id, :w, :type, :desc, :issued, :expires, :at)
                """)
            .param("id", q.id()).param("w", q.workerId()).param("type", q.type().name())
            .param("desc", q.description()).param("issued", q.issuedOn()).param("expires", q.expiresOn())
            .param("at", Timestamp.from(q.createdAt()))
            .update();
    }

    @Override
    public boolean deleteQualification(UUID workerId, UUID qualificationId) {
        return jdbc.sql("delete from worker_qualification where id = :id and worker_id = :w")
            .param("id", qualificationId).param("w", workerId).update() == 1;
    }

    // ------------------------------------------------------------------ disponibilidad

    @Override
    public List<AvailabilitySlot> availabilityOf(UUID workerId) {
        return jdbc.sql("""
                select day_of_week, start_time, end_time from worker_availability
                where worker_id = :w order by day_of_week, start_time
                """)
            .param("w", workerId)
            .query((rs, n) -> new AvailabilitySlot(DayOfWeek.of(rs.getInt("day_of_week")),
                rs.getObject("start_time", LocalTime.class), rs.getObject("end_time", LocalTime.class)))
            .list();
    }

    @Override
    public void replaceAvailability(UUID workerId, List<AvailabilitySlot> slots) {
        jdbc.sql("delete from worker_availability where worker_id = :w").param("w", workerId).update();
        for (AvailabilitySlot s : slots) {
            jdbc.sql("""
                    insert into worker_availability (worker_id, day_of_week, start_time, end_time)
                    values (:w, :day, :start, :end)
                    """)
                .param("w", workerId).param("day", s.dayOfWeek().getValue())
                .param("start", s.start()).param("end", s.end())
                .update();
        }
    }

    // ------------------------------------------------------------------ ausencias

    @Override
    public List<Absence> absencesOf(UUID workerId, LocalDate from) {
        return jdbc.sql("select " + ABSENCE_COLUMNS
                + " from worker_absence where worker_id = :w and end_date >= :from order by start_date desc")
            .param("w", workerId).param("from", from).query(JdbcWorkerRepository::absence).list();
    }

    @Override
    public Optional<Absence> lockAbsence(UUID absenceId) {
        return jdbc.sql("select " + ABSENCE_COLUMNS + " from worker_absence where id = :id for update")
            .param("id", absenceId).query(JdbcWorkerRepository::absence).optional();
    }

    @Override
    public boolean overlapsActiveAbsence(UUID workerId, LocalDate start, LocalDate end, UUID excludeAbsenceId) {
        return jdbc.sql("""
                select exists (select 1 from worker_absence
                               where worker_id = :w and status in ('SOLICITADA', 'APROBADA')
                                 and start_date <= :end and end_date >= :start
                                 and (cast(:ex as uuid) is null or id <> :ex))
                """)
            .param("w", workerId).param("start", start).param("end", end).param("ex", excludeAbsenceId)
            .query(Boolean.class).single();
    }

    @Override
    public List<Absence> pendingAbsences() {
        return jdbc.sql("select " + ABSENCE_COLUMNS
                + " from worker_absence where status = 'SOLICITADA' order by created_at")
            .query(JdbcWorkerRepository::absence).list();
    }

    @Override
    public void insertAbsence(Absence a) {
        jdbc.sql("""
                insert into worker_absence (id, worker_id, type, start_date, end_date, status, reason, requested_by,
                                            decided_by, decided_at, created_at, version)
                values (:id, :w, :type, :start, :end, :status, :reason, :req, :dec, :decAt, :at, 0)
                """)
            .param("id", a.id()).param("w", a.workerId()).param("type", a.type().name())
            .param("start", a.startDate()).param("end", a.endDate()).param("status", a.status().name())
            .param("reason", a.reason()).param("req", a.requestedBy()).param("dec", a.decidedBy())
            .param("decAt", ts(a.decidedAt())).param("at", Timestamp.from(a.createdAt()))
            .update();
    }

    @Override
    public void updateAbsence(Absence a, long expectedVersion) {
        int n = jdbc.sql("""
                update worker_absence set status = :status, decided_by = :dec, decided_at = :decAt,
                       version = version + 1
                where id = :id and version = :version
                """)
            .param("id", a.id()).param("version", expectedVersion).param("status", a.status().name())
            .param("dec", a.decidedBy()).param("decAt", ts(a.decidedAt()))
            .update();
        requireOne(n);
    }

    // ------------------------------------------------------------------ mapeo

    private static void requireOne(int updated) {
        if (updated != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Worker worker(ResultSet rs, int n) throws SQLException {
        return new Worker(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
            new WorkerData(rs.getString("full_name"), rs.getString("tax_id"), rs.getString("email"),
                rs.getString("phone"), rs.getString("address"), rs.getString("city"), rs.getString("notes")),
            RecordStatus.valueOf(rs.getString("status")), rs.getTimestamp("created_at").toInstant(),
            rs.getLong("version"));
    }

    private static Absence absence(ResultSet rs, int n) throws SQLException {
        Timestamp decided = rs.getTimestamp("decided_at");
        return new Absence(rs.getObject("id", UUID.class), rs.getObject("worker_id", UUID.class),
            AbsenceType.valueOf(rs.getString("type")), rs.getObject("start_date", LocalDate.class),
            rs.getObject("end_date", LocalDate.class), AbsenceStatus.valueOf(rs.getString("status")),
            rs.getString("reason"), rs.getObject("requested_by", UUID.class), rs.getObject("decided_by", UUID.class),
            decided == null ? null : decided.toInstant(), rs.getTimestamp("created_at").toInstant(),
            rs.getLong("version"));
    }
}
