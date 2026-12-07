package com.somoscuidadores.pv.reports.infrastructure.persistence;

import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ClientRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.DayRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ReasonRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.Totals;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.TypeRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.WorkerRow;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.DayLoad;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.Reviews;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.Today;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.Upcoming;
import com.somoscuidadores.pv.reports.application.port.output.ReportsRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Agregados con SQL sobre servicios, ejecuciones, propuestas, km, ausencias y liquidaciones. Los días son de
 * Europe/Madrid ({@code scheduled_start at time zone 'Europe/Madrid'}).
 */
@Repository
class JdbcReportsRepository implements ReportsRepository {

    private static final String DAY = "(s.scheduled_start at time zone 'Europe/Madrid')::date";
    /** Minutos (con decimales) de un intervalo. */
    private static String minutes(String interval) {
        return "extract(epoch from (" + interval + ")) / 60";
    }

    private final JdbcClient jdbc;

    JdbcReportsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ================================================================== panel

    @Override
    public Today today(Instant dayStart, Instant dayEnd, Instant notCheckedInBefore) {
        return jdbc.sql("""
                select count(*) filter (where s.status <> 'CANCELADO') as total,
                       count(*) filter (where s.status in ('PENDIENTE', 'OFERTADO')) as unassigned,
                       count(*) filter (where s.status = 'ASIGNADO' and e.service_id is null) as assigned,
                       count(*) filter (where s.status = 'ASIGNADO' and e.actual_start is not null
                                        and e.actual_end is null) as in_progress,
                       count(*) filter (where s.status = 'REALIZADO') as done,
                       count(*) filter (where s.status = 'CANCELADO') as cancelled,
                       count(*) filter (where s.status = 'ASIGNADO' and e.service_id is null
                                        and s.scheduled_start < :late) as not_checked_in
                from service s left join service_execution e on e.service_id = s.id
                where s.scheduled_start >= :from and s.scheduled_start < :to
                """)
            .param("from", odt(dayStart)).param("to", odt(dayEnd)).param("late", odt(notCheckedInBefore))
            .query((rs, n) -> new Today(rs.getInt("total"), rs.getInt("unassigned"), rs.getInt("assigned"),
                rs.getInt("in_progress"), rs.getInt("done"), rs.getInt("cancelled"), rs.getInt("not_checked_in")))
            .single();
    }

    @Override
    public Upcoming upcoming(Instant from, Instant to) {
        return jdbc.sql("""
                select count(*) filter (where s.status in ('PENDIENTE', 'OFERTADO')) as unassigned,
                       count(*) filter (where exists (select 1 from service_assignment a
                                                      where a.service_id = s.id and a.status = 'PROPUESTA')) as offers
                from service s
                where s.scheduled_start >= :from and s.scheduled_start < :to and s.status <> 'CANCELADO'
                """)
            .param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> new Upcoming(rs.getInt("unassigned"), rs.getInt("offers")))
            .single();
    }

    @Override
    public Reviews reviews(Instant kmFrom, Instant kmTo) {
        return jdbc.sql("""
                select (select count(*) from mileage_record m join service s on s.id = m.service_id
                        where m.km_authorized is null and m.km_calculated is null
                          and s.scheduled_start >= :from and s.scheduled_start < :to) as km,
                       (select count(*) from worker_absence where status = 'SOLICITADA') as absences,
                       (select count(*) from settlement where status = 'BORRADOR') as drafts
                """)
            .param("from", odt(kmFrom)).param("to", odt(kmTo))
            .query((rs, n) -> new Reviews(rs.getInt("km"), rs.getInt("absences"), rs.getInt("drafts")))
            .single();
    }

    @Override
    public List<DayLoad> load(LocalDate firstDay, LocalDate lastDay) {
        return jdbc.sql("""
                select d::date as day,
                       count(s.id) filter (where s.status = 'ASIGNADO') as assigned,
                       count(s.id) filter (where s.status in ('PENDIENTE', 'OFERTADO')) as unassigned,
                       count(s.id) filter (where s.status = 'REALIZADO') as done
                from generate_series(cast(:first as date), cast(:last as date), interval '1 day') d
                left join service s on (s.scheduled_start at time zone 'Europe/Madrid')::date = d::date
                group by d order by d
                """)
            .param("first", firstDay).param("last", lastDay)
            .query((rs, n) -> new DayLoad(rs.getObject("day", LocalDate.class), rs.getInt("assigned"),
                rs.getInt("unassigned"), rs.getInt("done")))
            .list();
    }

    // ================================================================== informe de actividad

    @Override
    public Totals totals(Instant from, Instant to, int punctualMinutes) {
        Totals services = jdbc.sql("""
                select count(*) filter (where s.status <> 'CANCELADO') as scheduled,
                       count(*) filter (where s.status = 'REALIZADO') as done,
                       count(*) filter (where s.status = 'CANCELADO') as cancelled,
                       round(coalesce(sum(%s) filter (where s.status = 'REALIZADO'), 0)) as planned,
                       round(coalesce(sum(%s) filter (where s.status = 'REALIZADO'), 0)) as real,
                       count(*) filter (where s.status = 'REALIZADO' and e.start_source = 'TRABAJADOR') as checked,
                       count(*) filter (where s.status = 'REALIZADO' and e.start_source = 'TRABAJADOR'
                                        and e.actual_start <= s.scheduled_start + make_interval(mins => :punctual))
                           as punctual,
                       round(avg(greatest(0, %s)) filter (where s.status = 'REALIZADO'
                                                          and e.start_source = 'TRABAJADOR')) as delay,
                       count(*) filter (where s.status = 'REALIZADO' and e.start_source = 'OFICINA') as office
                from service s left join service_execution e on e.service_id = s.id
                where s.scheduled_start >= :from and s.scheduled_start < :to
                """.formatted(minutes("s.scheduled_end - s.scheduled_start"), minutes("e.actual_end - e.actual_start"),
                minutes("e.actual_start - s.scheduled_start")))
            .param("from", odt(from)).param("to", odt(to)).param("punctual", punctualMinutes)
            .query((rs, n) -> new Totals(rs.getInt("scheduled"), rs.getInt("done"), rs.getInt("cancelled"),
                rs.getInt("scheduled") - rs.getInt("done"), rs.getInt("planned"), rs.getInt("real"),
                rs.getInt("checked"), rs.getInt("punctual"), integer(rs, "delay"), rs.getInt("office"), 0, 0, null))
            .single();
        return jdbc.sql("""
                select count(*) filter (where a.responded_at is not null and a.status <> 'RECHAZADA') as accepted,
                       count(*) filter (where a.status = 'RECHAZADA') as rejected,
                       round(avg(%s) filter (where a.responded_at is not null and a.status <> 'RECHAZADA')) as accept
                from service_assignment a join service s on s.id = a.service_id
                where a.source = 'OFERTA' and s.scheduled_start >= :from and s.scheduled_start < :to
                """.formatted(minutes("a.responded_at - a.created_at")))
            .param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> new Totals(services.scheduled(), services.done(), services.cancelled(),
                services.pending(), services.plannedMinutes(), services.realMinutes(), services.withCheckIn(),
                services.punctual(), services.avgDelayMinutes(), services.officeRecorded(), rs.getInt("accepted"),
                rs.getInt("rejected"), integer(rs, "accept")))
            .single();
    }

    @Override
    public List<DayRow> days(LocalDate firstDay, LocalDate lastDay) {
        return jdbc.sql("""
                select d::date as day,
                       count(s.id) filter (where s.status <> 'CANCELADO') as scheduled,
                       count(s.id) filter (where s.status = 'REALIZADO') as done,
                       count(s.id) filter (where s.status = 'CANCELADO') as cancelled,
                       round(coalesce(sum(%s) filter (where s.status = 'REALIZADO'), 0)) as real
                from generate_series(cast(:first as date), cast(:last as date), interval '1 day') d
                left join service s on %s = d::date
                left join service_execution e on e.service_id = s.id
                group by d order by d
                """.formatted(minutes("e.actual_end - e.actual_start"), DAY))
            .param("first", firstDay).param("last", lastDay)
            .query((rs, n) -> new DayRow(rs.getObject("day", LocalDate.class), rs.getInt("scheduled"),
                rs.getInt("done"), rs.getInt("cancelled"), rs.getInt("real")))
            .list();
    }

    @Override
    public List<TypeRow> types(Instant from, Instant to) {
        return jdbc.sql("""
                select t.name,
                       count(*) filter (where s.status = 'REALIZADO') as done,
                       round(coalesce(sum(%s) filter (where s.status = 'REALIZADO'), 0)) as real,
                       count(*) filter (where s.status = 'CANCELADO') as cancelled
                from service s join service_type t on t.id = s.service_type_id
                left join service_execution e on e.service_id = s.id
                where s.scheduled_start >= :from and s.scheduled_start < :to
                group by t.name
                having count(*) filter (where s.status in ('REALIZADO', 'CANCELADO')) > 0
                order by done desc, t.name
                """.formatted(minutes("e.actual_end - e.actual_start")))
            .param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> new TypeRow(rs.getString("name"), rs.getInt("done"), rs.getInt("real"),
                rs.getInt("cancelled")))
            .list();
    }

    @Override
    public List<WorkerRow> workers(Instant from, Instant to, int punctualMinutes) {
        Map<UUID, WorkerRow> rows = new LinkedHashMap<>();
        jdbc.sql("""
                select w.id, w.full_name, count(*) as done,
                       round(coalesce(sum(%s), 0)) as real,
                       count(*) filter (where e.start_source = 'TRABAJADOR') as checked,
                       count(*) filter (where e.start_source = 'TRABAJADOR'
                                        and e.actual_start <= s.scheduled_start + make_interval(mins => :punctual))
                           as punctual,
                       round(avg(greatest(0, %s)) filter (where e.start_source = 'TRABAJADOR')) as delay
                from service s join service_execution e on e.service_id = s.id join worker w on w.id = e.worker_id
                where s.status = 'REALIZADO' and s.scheduled_start >= :from and s.scheduled_start < :to
                group by w.id, w.full_name
                order by done desc, w.full_name
                """.formatted(minutes("e.actual_end - e.actual_start"), minutes("e.actual_start - s.scheduled_start")))
            .param("from", odt(from)).param("to", odt(to)).param("punctual", punctualMinutes)
            .query((rs, n) -> new WorkerRow(rs.getObject("id", UUID.class), rs.getString("full_name"),
                rs.getInt("done"), rs.getInt("real"), rs.getInt("checked"), rs.getInt("punctual"),
                integer(rs, "delay"), 0, 0))
            .list().forEach(r -> rows.put(r.workerId(), r));
        jdbc.sql("""
                select w.id, w.full_name,
                       count(*) filter (where a.responded_at is not null and a.status <> 'RECHAZADA') as accepted,
                       count(*) filter (where a.status = 'RECHAZADA') as rejected
                from service_assignment a join service s on s.id = a.service_id join worker w on w.id = a.worker_id
                where a.source = 'OFERTA' and s.scheduled_start >= :from and s.scheduled_start < :to
                group by w.id, w.full_name
                having count(*) filter (where a.responded_at is not null) > 0
                """)
            .param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> {
                UUID id = rs.getObject("id", UUID.class);
                WorkerRow r = rows.get(id);
                rows.put(id, r == null
                    ? new WorkerRow(id, rs.getString("full_name"), 0, 0, 0, 0, null, rs.getInt("accepted"),
                        rs.getInt("rejected"))
                    : new WorkerRow(id, r.workerName(), r.done(), r.realMinutes(), r.withCheckIn(), r.punctual(),
                        r.avgDelayMinutes(), rs.getInt("accepted"), rs.getInt("rejected")));
                return id;
            })
            .list();
        return List.copyOf(rows.values());
    }

    @Override
    public List<ClientRow> clients(Instant from, Instant to) {
        return jdbc.sql("""
                select c.id, c.full_name,
                       count(*) filter (where s.status = 'REALIZADO') as done,
                       round(coalesce(sum(%s) filter (where s.status = 'REALIZADO'), 0)) as real,
                       count(*) filter (where s.status = 'CANCELADO') as cancelled
                from service s join client c on c.id = s.client_id
                left join service_execution e on e.service_id = s.id
                where s.scheduled_start >= :from and s.scheduled_start < :to
                group by c.id, c.full_name
                having count(*) filter (where s.status in ('REALIZADO', 'CANCELADO')) > 0
                order by real desc, c.full_name
                """.formatted(minutes("e.actual_end - e.actual_start")))
            .param("from", odt(from)).param("to", odt(to))
            .query((rs, n) -> new ClientRow(rs.getObject("id", UUID.class), rs.getString("full_name"),
                rs.getInt("done"), rs.getInt("real"), rs.getInt("cancelled")))
            .list();
    }

    @Override
    public List<ReasonRow> cancelReasons(Instant from, Instant to, int limit) {
        return jdbc.sql("""
                select coalesce(nullif(btrim(s.cancel_reason), ''), '(sin motivo)') as reason, count(*) as n
                from service s
                where s.status = 'CANCELADO' and s.scheduled_start >= :from and s.scheduled_start < :to
                group by 1 order by n desc, reason
                limit :limit
                """)
            .param("from", odt(from)).param("to", odt(to)).param("limit", limit)
            .query((rs, n) -> new ReasonRow(rs.getString("reason"), rs.getInt("n")))
            .list();
    }

    // ------------------------------------------------------------------ auxiliares

    private static OffsetDateTime odt(Instant i) {
        return i.atOffset(ZoneOffset.UTC);
    }

    private static Integer integer(ResultSet rs, String column) throws SQLException {
        Object v = rs.getObject(column);
        return v == null ? null : ((Number) v).intValue();
    }
}
