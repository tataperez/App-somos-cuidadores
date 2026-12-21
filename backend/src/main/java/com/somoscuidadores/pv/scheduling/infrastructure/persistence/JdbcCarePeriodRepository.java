package com.somoscuidadores.pv.scheduling.infrastructure.persistence;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodDay;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodEvent;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodSummary;
import com.somoscuidadores.pv.scheduling.application.port.output.CarePeriodRepository;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriod;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodEventKind;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Periodos de asistencia hospitalaria. Las lecturas unen nombres de otros módulos (solo lectura). */
@Repository
class JdbcCarePeriodRepository implements CarePeriodRepository {

    private static final String COLUMNS = "p.id, p.care_recipient_id, p.client_id, p.service_type_id, p.worker_id, "
        + "p.start_date, p.expected_end_date, p.actual_end_date, p.shift_start, p.shift_end, p.place, p.notes, "
        + "p.status, p.created_by, p.created_at, p.version";

    private static final String SUMMARY = """
        select p.id, p.care_recipient_id, r.full_name as recipient_name, c.full_name as client_name, p.worker_id,
               w.full_name as worker_name, p.start_date, p.expected_end_date, p.actual_end_date, p.shift_start,
               p.shift_end, p.place, p.status,
               (select count(*) from care_period_event e where e.period_id = p.id and e.kind = 'PRORROGA') as extensions
        from care_period p
        join care_recipient r on r.id = p.care_recipient_id
        join client c on c.id = p.client_id
        left join worker w on w.id = p.worker_id
        """;

    private final JdbcClient jdbc;

    JdbcCarePeriodRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(CarePeriod p) {
        jdbc.sql("""
                insert into care_period (id, care_recipient_id, client_id, service_type_id, worker_id, start_date,
                    expected_end_date, actual_end_date, shift_start, shift_end, place, notes, status, created_by,
                    created_at, updated_at, version)
                values (:id, :recipient, :client, :type, :worker, :start, :end, :actualEnd, :shiftStart, :shiftEnd,
                    :place, :notes, :status, :createdBy, :createdAt, :createdAt, 0)
                """)
            .param("id", p.id()).param("recipient", p.careRecipientId()).param("client", p.clientId())
            .param("type", p.serviceTypeId()).param("worker", p.workerId()).param("start", p.startDate())
            .param("end", p.expectedEndDate()).param("actualEnd", p.actualEndDate())
            .param("shiftStart", p.shiftStart()).param("shiftEnd", p.shiftEnd()).param("place", p.place())
            .param("notes", p.notes()).param("status", p.status().name()).param("createdBy", p.createdBy())
            .param("createdAt", odt(p.createdAt()))
            .update();
    }

    @Override
    public void update(CarePeriod p, long expectedVersion) {
        int n = jdbc.sql("""
                update care_period set worker_id = :worker, expected_end_date = :end, actual_end_date = :actualEnd,
                    status = :status, updated_at = now(), version = version + 1
                where id = :id and version = :version
                """)
            .param("worker", p.workerId()).param("end", p.expectedEndDate()).param("actualEnd", p.actualEndDate())
            .param("status", p.status().name()).param("id", p.id()).param("version", expectedVersion)
            .update();
        if (n == 0) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    @Override
    public Optional<CarePeriod> find(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from care_period p where p.id = :id")
            .param("id", id).query(JdbcCarePeriodRepository::period).optional();
    }

    @Override
    public Optional<CarePeriod> lock(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from care_period p where p.id = :id for update")
            .param("id", id).query(JdbcCarePeriodRepository::period).optional();
    }

    @Override
    public List<PeriodSummary> list(CarePeriodStatus status, LocalDate today) {
        return jdbc.sql(SUMMARY + """
                where (cast(:status as varchar) is null or p.status = :status)
                order by case when p.status = 'ACTIVO' then 0 else 1 end, p.expected_end_date, p.start_date
                limit 500
                """)
            .param("status", status == null ? null : status.name())
            .query((rs, n) -> summary(rs, today)).list();
    }

    @Override
    public Optional<PeriodSummary> summary(UUID id, LocalDate today) {
        return jdbc.sql(SUMMARY + " where p.id = :id").param("id", id)
            .query((rs, n) -> summary(rs, today)).optional();
    }

    @Override
    public void insertEvent(UUID periodId, CarePeriodEventKind kind, LocalDate previousEnd, LocalDate newEnd,
                            UUID workerId, String note, UUID actorUserId, Instant at) {
        jdbc.sql("""
                insert into care_period_event (id, period_id, kind, previous_end, new_end, worker_id, note,
                    actor_user_id, created_at)
                values (:id, :period, :kind, :previousEnd, :newEnd, :worker, :note, :actor, :at)
                """)
            .param("id", UUID.randomUUID()).param("period", periodId).param("kind", kind.name())
            .param("previousEnd", previousEnd).param("newEnd", newEnd).param("worker", workerId)
            .param("note", note).param("actor", actorUserId).param("at", odt(at))
            .update();
    }

    @Override
    public List<PeriodEvent> events(UUID periodId) {
        return jdbc.sql("""
                select e.kind, e.created_at, e.previous_end, e.new_end, w.full_name as worker_name, e.note,
                       u.full_name as actor_name
                from care_period_event e
                left join worker w on w.id = e.worker_id
                left join app_user u on u.id = e.actor_user_id
                where e.period_id = :p
                order by e.seq
                """)
            .param("p", periodId)
            .query((rs, n) -> {
                CarePeriodEventKind kind = CarePeriodEventKind.valueOf(rs.getString("kind"));
                return new PeriodEvent(kind.name(), kind.label(), instant(rs, "created_at"),
                    rs.getObject("previous_end", LocalDate.class), rs.getObject("new_end", LocalDate.class),
                    rs.getString("worker_name"), rs.getString("note"), rs.getString("actor_name"));
            })
            .list();
    }

    @Override
    public void linkService(UUID serviceId, UUID periodId, LocalDate day) {
        jdbc.sql("update service set care_period_id = :p, period_day = :d where id = :s")
            .param("p", periodId).param("d", day).param("s", serviceId).update();
    }

    @Override
    public List<PeriodDay> days(UUID periodId) {
        return jdbc.sql("""
                select s.id, s.period_day, s.scheduled_start, s.scheduled_end, s.status, a.worker_id,
                       w.full_name as worker_name,
                       case when x.actual_end is not null
                            then round(extract(epoch from (x.actual_end - x.actual_start)) / 60) end as minutes
                from service s
                left join service_assignment a on a.service_id = s.id and a.status = 'ACTIVA'
                left join worker w on w.id = a.worker_id
                left join service_execution x on x.service_id = s.id
                where s.care_period_id = :p and s.status <> 'CANCELADO'
                order by s.period_day
                """)
            .param("p", periodId)
            .query((rs, n) -> new PeriodDay(rs.getObject("id", UUID.class), rs.getObject("period_day", LocalDate.class),
                instant(rs, "scheduled_start"), instant(rs, "scheduled_end"), rs.getString("status"),
                rs.getObject("worker_id", UUID.class), rs.getString("worker_name"),
                rs.getObject("minutes") == null ? null : rs.getLong("minutes")))
            .list();
    }

    @Override
    public Optional<UUID> typeIdByCode(String code) {
        return jdbc.sql("select id from service_type where code = :c").param("c", code).query(UUID.class).optional();
    }

    @Override
    public List<CarePeriod> activeEndingOn(LocalDate day) {
        return jdbc.sql("select " + COLUMNS + " from care_period p where p.status = 'ACTIVO' and p.expected_end_date = :d")
            .param("d", day).query(JdbcCarePeriodRepository::period).list();
    }

    private static PeriodSummary summary(ResultSet rs, LocalDate today) throws SQLException {
        CarePeriodStatus status = CarePeriodStatus.valueOf(rs.getString("status"));
        LocalDate end = rs.getObject("expected_end_date", LocalDate.class);
        boolean active = status == CarePeriodStatus.ACTIVO;
        return new PeriodSummary(rs.getObject("id", UUID.class), rs.getObject("care_recipient_id", UUID.class),
            rs.getString("recipient_name"), rs.getString("client_name"), rs.getObject("worker_id", UUID.class),
            rs.getString("worker_name"), rs.getObject("start_date", LocalDate.class), end,
            rs.getObject("actual_end_date", LocalDate.class), rs.getObject("shift_start", LocalTime.class),
            rs.getObject("shift_end", LocalTime.class), rs.getString("place"), status, rs.getInt("extensions"),
            active && end.equals(today.plusDays(1)), active && end.isBefore(today));
    }

    private static CarePeriod period(ResultSet rs, int n) throws SQLException {
        return new CarePeriod(rs.getObject("id", UUID.class), rs.getObject("care_recipient_id", UUID.class),
            rs.getObject("client_id", UUID.class), rs.getObject("service_type_id", UUID.class),
            rs.getObject("worker_id", UUID.class), rs.getObject("start_date", LocalDate.class),
            rs.getObject("expected_end_date", LocalDate.class), rs.getObject("actual_end_date", LocalDate.class),
            rs.getObject("shift_start", LocalTime.class), rs.getObject("shift_end", LocalTime.class),
            rs.getString("place"), rs.getString("notes"), CarePeriodStatus.valueOf(rs.getString("status")),
            rs.getObject("created_by", UUID.class), instant(rs, "created_at"), rs.getLong("version"));
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }
}
