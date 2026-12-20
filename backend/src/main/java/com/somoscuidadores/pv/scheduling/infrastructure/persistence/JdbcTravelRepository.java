package com.somoscuidadores.pv.scheduling.infrastructure.persistence;

import com.somoscuidadores.pv.scheduling.application.port.output.TravelRepository;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTravelRepository implements TravelRepository {

    private static final String COLUMNS = "service_id, assignment_id, worker_id, started_at, started_synced_at, "
        + "arrived_at, arrived_synced_at, version";

    private final JdbcClient jdbc;

    JdbcTravelRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ServiceTravel> find(UUID serviceId) {
        return jdbc.sql("select " + COLUMNS + " from service_travel where service_id = :s")
            .param("s", serviceId).query(JdbcTravelRepository::travel).optional();
    }

    @Override
    public void insert(ServiceTravel t) {
        jdbc.sql("""
                insert into service_travel (service_id, assignment_id, worker_id, started_at, started_synced_at,
                                            version)
                values (:s, :a, :w, :started, :startedSynced, 0)
                """)
            .param("s", t.serviceId()).param("a", t.assignmentId()).param("w", t.workerId())
            .param("started", odt(t.startedAt())).param("startedSynced", odt(t.startedSyncedAt()))
            .update();
    }

    @Override
    public void update(ServiceTravel t, long expectedVersion) {
        int n = jdbc.sql("""
                update service_travel set arrived_at = :arrived, arrived_synced_at = :arrivedSynced,
                       updated_at = now(), version = version + 1
                where service_id = :s and version = :version
                """)
            .param("s", t.serviceId()).param("version", expectedVersion)
            .param("arrived", odt(t.arrivedAt())).param("arrivedSynced", odt(t.arrivedSyncedAt()))
            .update();
        if (n != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    private static ServiceTravel travel(ResultSet rs, int n) throws SQLException {
        return new ServiceTravel(rs.getObject("service_id", UUID.class), rs.getObject("assignment_id", UUID.class),
            rs.getObject("worker_id", UUID.class), instant(rs, "started_at"), instant(rs, "started_synced_at"),
            instant(rs, "arrived_at"), instant(rs, "arrived_synced_at"), rs.getLong("version"));
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }
}
