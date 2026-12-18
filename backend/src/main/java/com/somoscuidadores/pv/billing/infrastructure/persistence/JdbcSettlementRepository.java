package com.somoscuidadores.pv.billing.infrastructure.persistence;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementQuery;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementSummary;
import com.somoscuidadores.pv.billing.application.port.output.SettlementRepository;
import com.somoscuidadores.pv.billing.domain.exception.ServiceAlreadySettledException;
import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.Receivable;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Payment;
import com.somoscuidadores.pv.billing.domain.model.Settlement;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.billing.domain.model.SettlementStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSettlementRepository implements SettlementRepository {

    private static final String COLUMNS = """
        s.id, s.party, coalesce(s.client_id, s.worker_id) as party_id, s.period_from, s.period_to, s.status,
        s.lines_total, s.adjustments_total, s.total, s.paid_total, s.created_by, s.created_at, s.approved_by, s.approved_at,
        s.paid_at, s.cancelled_at, s.cancel_reason, s.version""";

    private static final String LINE_COLUMNS = """
        id, settlement_id, party, service_id, assignment_id, service_start, label, minutes, weekend_minutes,
        night_minutes, holiday_minutes, rate_id, hourly_amount, weekend_hourly_amount, per_km_amount, night_pct, holiday_pct, base_amount,
        supplement_amount, km, km_amount, total, issues""";

    private static final String ISSUE_SEPARATOR = "\n";

    /** Las mismas columnas con el alias de la tabla de líneas (id, party y total también existen en settlement). */
    private static final String PREFIXED_LINE_COLUMNS = Arrays.stream(LINE_COLUMNS.split(","))
        .map(c -> "l." + c.strip()).collect(java.util.stream.Collectors.joining(", "));

    private final JdbcClient jdbc;

    JdbcSettlementRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<SettlementSummary> search(SettlementQuery q) {
        return jdbc.sql("select " + COLUMNS + """
                , coalesce(c.full_name, w.full_name) as party_name,
                  (select count(*) from settlement_line l where l.settlement_id = s.id) as lines,
                  (select count(*) from settlement_line l where l.settlement_id = s.id and l.issues is not null)
                      as issues
                from settlement s
                left join client c on c.id = s.client_id
                left join worker w on w.id = s.worker_id
                where (cast(:party as varchar) is null or s.party = :party)
                  and (cast(:status as varchar) is null or s.status = :status)
                  and (cast(:from as date) is null or s.period_to >= :from)
                  and (cast(:to as date) is null or s.period_from <= :to)
                  and (cast(:partyId as uuid) is null or s.worker_id = :partyId or s.client_id = :partyId)
                order by s.period_from desc, s.created_at desc
                limit 500
                """)
            .param("party", q.party() == null ? null : q.party().name())
            .param("status", q.status() == null ? null : q.status().name())
            .param("from", q.from()).param("to", q.to()).param("partyId", q.partyId())
            .query((rs, n) -> new SettlementSummary(settlement(rs, n), rs.getString("party_name"),
                rs.getInt("lines"), rs.getInt("issues")))
            .list();
    }

    @Override
    public Optional<Settlement> findById(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from settlement s where s.id = :id").param("id", id)
            .query(JdbcSettlementRepository::settlement).optional();
    }

    @Override
    public Optional<Settlement> lockById(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from settlement s where s.id = :id for update").param("id", id)
            .query(JdbcSettlementRepository::settlement).optional();
    }

    @Override
    public void insert(Settlement s) {
        jdbc.sql("""
                insert into settlement (id, party, client_id, worker_id, period_from, period_to, status, lines_total,
                                        adjustments_total, total, created_by, created_at, version)
                values (:id, :party, :client, :worker, :from, :to, :status, :lines, :adj, :total, :by, :at, 0)
                """)
            .param("id", s.id()).param("party", s.party().name())
            .param("client", s.party() == Party.CLIENTE ? s.partyId() : null)
            .param("worker", s.party() == Party.TRABAJADOR ? s.partyId() : null)
            .param("from", s.periodFrom()).param("to", s.periodTo()).param("status", s.status().name())
            .param("lines", s.linesTotal()).param("adj", s.adjustmentsTotal()).param("total", s.total())
            .param("by", s.createdBy()).param("at", odt(s.createdAt()))
            .update();
    }

    @Override
    public void update(Settlement s, long expectedVersion) {
        int n = jdbc.sql("""
                update settlement set status = :status, lines_total = :lines, adjustments_total = :adj, total = :total,
                       paid_total = :paid,
                       approved_by = :approvedBy, approved_at = :approvedAt, paid_at = :paidAt,
                       cancelled_at = :cancelledAt, cancel_reason = :reason, updated_at = now(), version = version + 1
                where id = :id and version = :version
                """)
            .param("id", s.id()).param("version", expectedVersion).param("status", s.status().name())
            .param("lines", s.linesTotal()).param("adj", s.adjustmentsTotal()).param("total", s.total())
            .param("paid", s.paidTotal())
            .param("approvedBy", s.approvedBy()).param("approvedAt", odt(s.approvedAt()))
            .param("paidAt", odt(s.paidAt())).param("cancelledAt", odt(s.cancelledAt()))
            .param("reason", s.cancelReason())
            .update();
        if (n != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    @Override
    public List<SettlementLine> lines(UUID settlementId) {
        return jdbc.sql("select " + LINE_COLUMNS + " from settlement_line where settlement_id = :s "
                + "order by service_start, id")
            .param("s", settlementId).query(JdbcSettlementRepository::line).list();
    }

    @Override
    public void insertLines(List<SettlementLine> lines) {
        try {
            for (SettlementLine l : lines) {
                jdbc.sql("""
                        insert into settlement_line (id, settlement_id, party, service_id, assignment_id, active,
                            service_start, label, minutes, weekend_minutes, night_minutes, holiday_minutes, rate_id,
                            hourly_amount, weekend_hourly_amount, per_km_amount, night_pct, holiday_pct, base_amount,
                            supplement_amount, km, km_amount, total, issues)
                        values (:id, :s, :party, :service, :assignment, true, :start, :label, :minutes, :weekend,
                            :night, :holiday, :rate, :hourly, :weekendHourly, :perKm, :nightPct, :holidayPct, :base,
                            :supp, :km, :kmAmount, :total, :issues)
                        """)
                    .param("id", l.id()).param("s", l.settlementId()).param("party", l.party().name())
                    .param("service", l.serviceId()).param("assignment", l.assignmentId())
                    .param("start", odt(l.serviceStart())).param("label", l.label().length() > 300
                        ? l.label().substring(0, 300) : l.label())
                    .param("minutes", l.minutes()).param("weekend", l.weekendMinutes())
                    .param("weekendHourly", l.weekendHourlyAmount()).param("night", l.nightMinutes())
                    .param("holiday", l.holidayMinutes()).param("rate", l.rateId())
                    .param("hourly", l.hourlyAmount()).param("perKm", l.perKmAmount())
                    .param("nightPct", l.nightPct()).param("holidayPct", l.holidayPct())
                    .param("base", l.baseAmount()).param("supp", l.supplementAmount()).param("km", l.km())
                    .param("kmAmount", l.kmAmount()).param("total", l.total())
                    .param("issues", l.issues().isEmpty() ? null : String.join(ISSUE_SEPARATOR, l.issues()))
                    .update();
            }
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("ux_settlement_line_service")) {
                throw new ServiceAlreadySettledException();
            }
            throw e;
        }
    }

    @Override
    public void deleteLines(UUID settlementId) {
        jdbc.sql("delete from settlement_line where settlement_id = :s").param("s", settlementId).update();
    }

    @Override
    public void deactivateLines(UUID settlementId) {
        jdbc.sql("update settlement_line set active = false where settlement_id = :s").param("s", settlementId)
            .update();
    }

    @Override
    public List<Adjustment> adjustments(UUID settlementId) {
        return jdbc.sql("""
                select id, settlement_id, amount, reason, created_by, created_at from settlement_adjustment
                where settlement_id = :s order by created_at, id
                """)
            .param("s", settlementId)
            .query((rs, n) -> new Adjustment(rs.getObject("id", UUID.class), rs.getObject("settlement_id", UUID.class),
                rs.getBigDecimal("amount"), rs.getString("reason"), rs.getObject("created_by", UUID.class),
                instant(rs, "created_at")))
            .list();
    }

    @Override
    public void insertAdjustment(Adjustment a) {
        jdbc.sql("""
                insert into settlement_adjustment (id, settlement_id, amount, reason, created_by, created_at)
                values (:id, :s, :amount, :reason, :by, :at)
                """)
            .param("id", a.id()).param("s", a.settlementId()).param("amount", a.amount()).param("reason", a.reason())
            .param("by", a.createdBy()).param("at", odt(a.createdAt()))
            .update();
    }

    @Override
    public Set<UUID> settledServiceIds(Collection<UUID> serviceIds, Party party, UUID exclude) {
        if (serviceIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(jdbc.sql("""
                select service_id from settlement_line
                where service_id in (:ids) and party = :party and active and settlement_id <> :exclude
                """)
            .param("ids", List.copyOf(serviceIds)).param("party", party.name()).param("exclude", exclude)
            .query(UUID.class).list());
    }

    @Override
    public String partyName(Party party, UUID partyId) {
        String table = party == Party.CLIENTE ? "client" : "worker";
        return jdbc.sql("select full_name from " + table + " where id = :id").param("id", partyId)
            .query(String.class).optional().orElse("(desconocido)");
    }

    // ------------------------------------------------------------------ pagos

    @Override
    public void insertPayment(Payment p) {
        jdbc.sql("""
                insert into settlement_payment (id, settlement_id, amount, paid_on, method, reference, created_by,
                                                created_at)
                values (:id, :s, :amount, :on, :method, :ref, :by, :at)
                """)
            .param("id", p.id()).param("s", p.settlementId()).param("amount", p.amount()).param("on", p.paidOn())
            .param("method", p.method().name()).param("ref", p.reference()).param("by", p.createdBy())
            .param("at", odt(p.createdAt()))
            .update();
    }

    @Override
    public List<Payment> payments(UUID settlementId) {
        return jdbc.sql("""
                select id, settlement_id, amount, paid_on, method, reference, created_by, created_at
                from settlement_payment where settlement_id = :s order by paid_on, created_at, id
                """)
            .param("s", settlementId)
            .query((rs, n) -> new Payment(rs.getObject("id", UUID.class), rs.getObject("settlement_id", UUID.class),
                rs.getBigDecimal("amount"), rs.getObject("paid_on", LocalDate.class),
                Payment.Method.valueOf(rs.getString("method")), rs.getString("reference"),
                rs.getObject("created_by", UUID.class), instant(rs, "created_at")))
            .list();
    }

    @Override
    public List<Receivable> receivables(Party party) {
        return jdbc.sql("""
                select s.id, coalesce(s.client_id, s.worker_id) as party_id,
                       coalesce(c.full_name, w.full_name) as party_name, s.period_from, s.period_to, s.total,
                       s.paid_total, s.approved_at
                from settlement s
                left join client c on c.id = s.client_id
                left join worker w on w.id = s.worker_id
                where s.party = :party and s.status = 'APROBADA' and s.total > s.paid_total
                order by s.approved_at, s.period_from
                """)
            .param("party", party.name())
            .query((rs, n) -> new Receivable(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                rs.getString("party_name"), rs.getObject("period_from", LocalDate.class),
                rs.getObject("period_to", LocalDate.class), rs.getBigDecimal("total"), rs.getBigDecimal("paid_total"),
                rs.getBigDecimal("total").subtract(rs.getBigDecimal("paid_total")), instant(rs, "approved_at")))
            .list();
    }

    @Override
    public List<PaymentRow> paymentsBetween(LocalDate from, LocalDate to) {
        return jdbc.sql("""
                select s.party, p.paid_on, p.amount from settlement_payment p join settlement s on s.id = p.settlement_id
                where p.paid_on between :from and :to order by p.paid_on
                """)
            .param("from", from).param("to", to)
            .query((rs, n) -> new PaymentRow(Party.valueOf(rs.getString("party")),
                rs.getObject("paid_on", LocalDate.class), rs.getBigDecimal("amount")))
            .list();
    }

    @Override
    public List<ActiveLine> activeLines(Collection<UUID> serviceIds) {
        if (serviceIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("select " + PREFIXED_LINE_COLUMNS + """
                , s.status as settlement_status
                from settlement_line l join settlement s on s.id = l.settlement_id
                where l.service_id in (:ids) and l.active and s.status <> 'ANULADA'
                """)
            .param("ids", List.copyOf(serviceIds))
            .query((rs, n) -> new ActiveLine(line(rs, n), SettlementStatus.valueOf(rs.getString("settlement_status"))))
            .list();
    }

    // ------------------------------------------------------------------ liquidación por servicio

    @Override
    public void markForService(UUID settlementId, UUID serviceId) {
        jdbc.sql("update settlement set service_id = :service where id = :id")
            .param("service", serviceId).param("id", settlementId).update();
    }

    @Override
    public Optional<UUID> serviceOf(UUID settlementId) {
        return jdbc.sql("select service_id from settlement where id = :id and service_id is not null")
            .param("id", settlementId).query(UUID.class).optional();
    }

    @Override
    public boolean isManual(UUID settlementId) {
        return Boolean.TRUE.equals(jdbc.sql("select manual_amount from settlement where id = :id")
            .param("id", settlementId).query(Boolean.class).optional().orElse(false));
    }

    @Override
    public void markManual(UUID settlementId) {
        jdbc.sql("update settlement set manual_amount = true where id = :id").param("id", settlementId).update();
    }

    @Override
    public java.util.Map<UUID, String> adjustmentAuthors(UUID settlementId) {
        java.util.Map<UUID, String> out = new java.util.HashMap<>();
        jdbc.sql("""
                select a.id, u.full_name, u.email from settlement_adjustment a
                left join app_user u on u.id = a.created_by
                where a.settlement_id = :id
                """)
            .param("id", settlementId)
            .query((rs, n) -> out.put(rs.getObject("id", UUID.class), rs.getString("full_name") == null ? null
                : rs.getString("full_name") + " (" + rs.getString("email") + ")"))
            .list();
        return out;
    }

    @Override
    public List<com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.WorkerTotals> workerTotals(LocalDate from, LocalDate to) {
        return jdbc.sql("""
                select w.id, w.full_name,
                       count(*) filter (where s.status in ('APROBADA', 'PAGADA')) as settlements,
                       coalesce(sum(s.total) filter (where s.status in ('APROBADA', 'PAGADA')), 0) as settled,
                       coalesce(sum(s.paid_total) filter (where s.status in ('APROBADA', 'PAGADA')), 0) as paid,
                       coalesce(sum(s.total - s.paid_total) filter (where s.status = 'APROBADA'), 0) as outstanding,
                       count(*) filter (where s.status = 'BORRADOR') as drafts,
                       coalesce(sum(s.total) filter (where s.status = 'BORRADOR'), 0) as draft_total
                from settlement s join worker w on w.id = s.worker_id
                where s.party = 'TRABAJADOR' and s.status <> 'ANULADA'
                  and s.period_to >= :from and s.period_from <= :to
                group by w.id, w.full_name
                order by w.full_name
                """)
            .param("from", from).param("to", to)
            .query((rs, n) -> new com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.WorkerTotals(rs.getObject("id", UUID.class), rs.getString("full_name"),
                rs.getInt("settlements"), rs.getBigDecimal("settled"), rs.getBigDecimal("paid"),
                rs.getBigDecimal("outstanding"), rs.getInt("drafts"), rs.getBigDecimal("draft_total")))
            .list();
    }

    // ------------------------------------------------------------------ mapeo

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    private static Settlement settlement(ResultSet rs, int n) throws SQLException {
        return new Settlement(rs.getObject("id", UUID.class), Party.valueOf(rs.getString("party")),
            rs.getObject("party_id", UUID.class), rs.getObject("period_from", LocalDate.class),
            rs.getObject("period_to", LocalDate.class), SettlementStatus.valueOf(rs.getString("status")),
            rs.getBigDecimal("lines_total"), rs.getBigDecimal("adjustments_total"), rs.getBigDecimal("total"),
            rs.getBigDecimal("paid_total"), rs.getObject("created_by", UUID.class), instant(rs, "created_at"), rs.getObject("approved_by", UUID.class),
            instant(rs, "approved_at"), instant(rs, "paid_at"), instant(rs, "cancelled_at"),
            rs.getString("cancel_reason"), rs.getLong("version"));
    }

    private static SettlementLine line(ResultSet rs, int n) throws SQLException {
        String issues = rs.getString("issues");
        return new SettlementLine(rs.getObject("id", UUID.class), rs.getObject("settlement_id", UUID.class),
            Party.valueOf(rs.getString("party")), rs.getObject("service_id", UUID.class),
            rs.getObject("assignment_id", UUID.class), instant(rs, "service_start"), rs.getString("label"),
            rs.getInt("minutes"), rs.getInt("weekend_minutes"), rs.getInt("night_minutes"), rs.getInt("holiday_minutes"),
            rs.getObject("rate_id", UUID.class), rs.getBigDecimal("hourly_amount"),
            rs.getBigDecimal("weekend_hourly_amount"), rs.getBigDecimal("per_km_amount"),
            rs.getBigDecimal("night_pct"), rs.getBigDecimal("holiday_pct"), rs.getBigDecimal("base_amount"),
            rs.getBigDecimal("supplement_amount"), rs.getBigDecimal("km"), rs.getBigDecimal("km_amount"),
            rs.getBigDecimal("total"), issues == null ? List.of() : Arrays.asList(issues.split(ISSUE_SEPARATOR)));
    }
}
