package com.somoscuidadores.pv.mileage.infrastructure.persistence;

import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageQuery;
import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageView;
import com.somoscuidadores.pv.mileage.application.port.output.MileageRepository;
import com.somoscuidadores.pv.mileage.domain.model.MileageKind;
import com.somoscuidadores.pv.mileage.domain.model.MileageRecord;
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

/** Las escrituras solo tocan {@code mileage_record}; las lecturas unen servicio y nombres para mostrarlos. */
@Repository
class JdbcMileageRepository implements MileageRepository {

    private static final String COLUMNS = """
        m.id, m.assignment_id, m.service_id, m.worker_id, m.kind, m.origin_address, m.destination_address,
        m.km_calculated, m.travel_minutes, m.routing_provider, m.calculated_at, m.calculation_error, m.km_declared,
        m.declared_at, m.km_authorized, m.authorized_by, m.authorized_at, m.authorization_reason,
        m.billable_to_client, m.payable_to_worker, m.created_at, m.version""";

    private static final String VIEW = "select " + COLUMNS + """
        , s.scheduled_start, w.full_name as worker_name, r.full_name as recipient_name, t.name as type_name
        from mileage_record m
        join service s on s.id = m.service_id
        join worker w on w.id = m.worker_id
        join care_recipient r on r.id = s.care_recipient_id
        join service_type t on t.id = s.service_type_id
        """;

    private final JdbcClient jdbc;

    JdbcMileageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<MileageRecord> findById(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from mileage_record m where m.id = :id")
            .param("id", id).query(JdbcMileageRepository::record).optional();
    }

    @Override
    public Optional<MileageRecord> find(UUID assignmentId, MileageKind kind) {
        return jdbc.sql("select " + COLUMNS + " from mileage_record m where m.assignment_id = :a and m.kind = :k")
            .param("a", assignmentId).param("k", kind.name()).query(JdbcMileageRepository::record).optional();
    }

    @Override
    public void insert(MileageRecord m) {
        jdbc.sql("""
                insert into mileage_record (id, assignment_id, service_id, worker_id, kind, origin_address,
                    destination_address, km_calculated, travel_minutes, routing_provider, calculated_at,
                    calculation_error, km_declared, declared_at, km_authorized, authorized_by, authorized_at,
                    authorization_reason, billable_to_client, payable_to_worker, created_at, updated_at, version)
                values (:id, :assignment, :service, :worker, :kind, :origin, :destination, :kmCalc, :minutes,
                    :provider, :calcAt, :calcError, :kmDecl, :declAt, :kmAuth, :authBy, :authAt, :reason,
                    :billable, :payable, :at, :at, 0)
                """)
            .param("id", m.id()).param("assignment", m.assignmentId()).param("service", m.serviceId())
            .param("worker", m.workerId()).param("kind", m.kind().name()).param("origin", m.originAddress())
            .param("destination", m.destinationAddress()).param("at", odt(m.createdAt()))
            .params(mutable(m))
            .update();
    }

    @Override
    public void update(MileageRecord m, long expectedVersion) {
        int n = jdbc.sql("""
                update mileage_record set km_calculated = :kmCalc, travel_minutes = :minutes,
                    routing_provider = :provider, calculated_at = :calcAt, calculation_error = :calcError,
                    km_declared = :kmDecl, declared_at = :declAt, km_authorized = :kmAuth, authorized_by = :authBy,
                    authorized_at = :authAt, authorization_reason = :reason, billable_to_client = :billable,
                    payable_to_worker = :payable, updated_at = now(), version = version + 1
                where id = :id and version = :version
                """)
            .param("id", m.id()).param("version", expectedVersion)
            .params(mutable(m))
            .update();
        if (n != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    @Override
    public List<MileageView> search(MileageQuery q) {
        OffsetDateTime from = q.from() == null ? null : odt(q.from().atStartOfDay(BusinessTime.ZONE).toInstant());
        OffsetDateTime to = q.to() == null ? null : odt(q.to().plusDays(1).atStartOfDay(BusinessTime.ZONE).toInstant());
        String status = q.status() == null ? null : q.status().name();
        return jdbc.sql(VIEW + """
                where (cast(:from as timestamptz) is null or s.scheduled_start >= :from)
                  and (cast(:to as timestamptz) is null or s.scheduled_start < :to)
                  and (cast(:service as uuid) is null or m.service_id = :service)
                  and (cast(:worker as uuid) is null or m.worker_id = :worker)
                  and (cast(:status as varchar) is null
                       or (:status = 'AUTORIZADO' and m.km_authorized is not null)
                       or (:status = 'CALCULADO' and m.km_authorized is null and m.km_calculated is not null)
                       or (:status = 'PENDIENTE' and m.km_authorized is null and m.km_calculated is null))
                order by s.scheduled_start, m.kind, m.id
                limit 500
                """)
            .param("from", from).param("to", to).param("service", q.serviceId()).param("worker", q.workerId())
            .param("status", status)
            .query(JdbcMileageRepository::view)
            .list();
    }

    @Override
    public Optional<MileageView> view(UUID id) {
        return jdbc.sql(VIEW + " where m.id = :id").param("id", id).query(JdbcMileageRepository::view).optional();
    }

    @Override
    public java.util.Map<UUID, com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm>
            totals(java.util.Collection<UUID> serviceIds) {
        java.util.Map<UUID, com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm> out =
            new java.util.HashMap<>();
        jdbc.sql("""
                select service_id,
                       coalesce(sum(coalesce(km_authorized, km_calculated)) filter (where billable_to_client), 0) as billable,
                       coalesce(sum(coalesce(km_authorized, km_calculated)) filter (where payable_to_worker), 0) as payable,
                       count(*) filter (where billable_to_client and km_authorized is null and km_calculated is null)
                           as pending_billable,
                       count(*) filter (where payable_to_worker and km_authorized is null and km_calculated is null)
                           as pending_payable,
                       coalesce(sum(coalesce(km_authorized, km_calculated, km_declared)), 0) as recorded,
                       coalesce(sum(km_declared) filter (where payable_to_worker and km_authorized is null
                                                         and km_calculated is null), 0) as pending_payable_km,
                       coalesce(sum(km_declared) filter (where billable_to_client and km_authorized is null
                                                         and km_calculated is null), 0) as pending_billable_km
                from mileage_record
                where service_id in (:ids)
                group by service_id
                """)
            .param("ids", java.util.List.copyOf(serviceIds))
            .query((rs, n) -> out.put(rs.getObject("service_id", UUID.class),
                new com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm(
                    rs.getBigDecimal("billable"), rs.getBigDecimal("payable"), rs.getInt("pending_billable"),
                    rs.getInt("pending_payable"), rs.getBigDecimal("recorded"),
                    rs.getBigDecimal("pending_payable_km"), rs.getBigDecimal("pending_billable_km"))))
            .list();
        return out;
    }

    // ------------------------------------------------------------------ mapeo

    private static java.util.Map<String, Object> mutable(MileageRecord m) {
        java.util.Map<String, Object> p = new java.util.HashMap<>();
        p.put("kmCalc", m.kmCalculated());
        p.put("minutes", m.travelMinutes());
        p.put("provider", m.routingProvider());
        p.put("calcAt", odt(m.calculatedAt()));
        p.put("calcError", m.calculationError());
        p.put("kmDecl", m.kmDeclared());
        p.put("declAt", odt(m.declaredAt()));
        p.put("kmAuth", m.kmAuthorized());
        p.put("authBy", m.authorizedBy());
        p.put("authAt", odt(m.authorizedAt()));
        p.put("reason", m.authorizationReason());
        p.put("billable", m.billableToClient());
        p.put("payable", m.payableToWorker());
        return p;
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    private static MileageRecord record(ResultSet rs, int n) throws SQLException {
        return new MileageRecord(rs.getObject("id", UUID.class), rs.getObject("assignment_id", UUID.class),
            rs.getObject("service_id", UUID.class), rs.getObject("worker_id", UUID.class),
            MileageKind.valueOf(rs.getString("kind")), rs.getString("origin_address"),
            rs.getString("destination_address"), rs.getBigDecimal("km_calculated"),
            (Integer) rs.getObject("travel_minutes"), rs.getString("routing_provider"), instant(rs, "calculated_at"),
            rs.getString("calculation_error"), rs.getBigDecimal("km_declared"), instant(rs, "declared_at"),
            rs.getBigDecimal("km_authorized"), rs.getObject("authorized_by", UUID.class), instant(rs, "authorized_at"),
            rs.getString("authorization_reason"), rs.getBoolean("billable_to_client"),
            rs.getBoolean("payable_to_worker"), instant(rs, "created_at"), rs.getLong("version"));
    }

    private static MileageView view(ResultSet rs, int n) throws SQLException {
        return new MileageView(record(rs, n), instant(rs, "scheduled_start"), rs.getString("worker_name"),
            rs.getString("recipient_name"), rs.getString("type_name"));
    }
}
