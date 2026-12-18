package com.somoscuidadores.pv.scheduling.infrastructure.persistence;

import com.somoscuidadores.pv.scheduling.application.port.output.TravelRepository;
import com.somoscuidadores.pv.scheduling.domain.model.GpsTrack;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import java.math.BigDecimal;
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

@Repository
class JdbcTravelRepository implements TravelRepository {

    private static final String COLUMNS = "service_id, assignment_id, worker_id, started_at, started_synced_at, start_lat, "
        + "start_lng, start_accuracy_m, arrived_at, arrived_synced_at, arrival_lat, arrival_lng, arrival_accuracy_m, "
        + "gps_km, gps_points, gps_rejected, gps_gaps, version";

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
                                            start_lat, start_lng, start_accuracy_m, version)
                values (:s, :a, :w, :started, :startedSynced, :lat, :lng, :acc, 0)
                """)
            .param("s", t.serviceId()).param("a", t.assignmentId()).param("w", t.workerId())
            .param("started", odt(t.startedAt())).param("startedSynced", odt(t.startedSyncedAt()))
            .param("lat", t.start() == null ? null : t.start().lat())
            .param("lng", t.start() == null ? null : t.start().lng())
            .param("acc", t.start() == null ? null : t.start().accuracyM())
            .update();
    }

    @Override
    public void update(ServiceTravel t, long expectedVersion) {
        int n = jdbc.sql("""
                update service_travel set arrived_at = :arrived, arrived_synced_at = :arrivedSynced,
                       arrival_lat = :lat, arrival_lng = :lng, arrival_accuracy_m = :acc, gps_km = :km,
                       gps_points = :points, gps_rejected = :rejected, gps_gaps = :gaps, updated_at = now(),
                       version = version + 1
                where service_id = :s and version = :version
                """)
            .param("s", t.serviceId()).param("version", expectedVersion)
            .param("arrived", odt(t.arrivedAt())).param("arrivedSynced", odt(t.arrivedSyncedAt()))
            .param("lat", t.arrival() == null ? null : t.arrival().lat())
            .param("lng", t.arrival() == null ? null : t.arrival().lng())
            .param("acc", t.arrival() == null ? null : t.arrival().accuracyM())
            .param("km", t.gpsKm()).param("points", t.gpsPoints()).param("rejected", t.gpsRejected())
            .param("gaps", t.gpsGaps())
            .update();
        if (n != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    @Override
    public void insertPoints(UUID serviceId, List<GpsTrack.Point> points) {
        for (GpsTrack.Point p : points) {
            jdbc.sql("""
                    insert into travel_point (service_id, recorded_at, lat, lng, accuracy_m)
                    values (:s, :at, :lat, :lng, :acc)
                    on conflict (service_id, recorded_at) do nothing
                    """)
                .param("s", serviceId).param("at", odt(p.at())).param("lat", round(p.lat(), 6))
                .param("lng", round(p.lng(), 6)).param("acc", round(p.accuracyM(), 1))
                .update();
        }
    }

    @Override
    public Optional<GpsTrack.Point> lastPoint(UUID serviceId) {
        return jdbc.sql("""
                select recorded_at, lat, lng, accuracy_m from travel_point where service_id = :s
                order by recorded_at desc limit 1
                """)
            .param("s", serviceId)
            .query((rs, n) -> new GpsTrack.Point(instant(rs, "recorded_at"), rs.getDouble("lat"), rs.getDouble("lng"),
                rs.getDouble("accuracy_m")))
            .optional();
    }

    @Override
    public Optional<Instant> noticeAcceptedAt(UUID workerId, String noticeVersion) {
        return jdbc.sql("select accepted_at from location_notice_ack where worker_id = :w and notice_version = :v")
            .param("w", workerId).param("v", noticeVersion)
            .query((rs, n) -> instant(rs, "accepted_at")).optional();
    }

    @Override
    public void acceptNotice(UUID workerId, String noticeVersion, Instant at) {
        jdbc.sql("""
                insert into location_notice_ack (worker_id, notice_version, accepted_at) values (:w, :v, :at)
                on conflict do nothing
                """)
            .param("w", workerId).param("v", noticeVersion).param("at", odt(at)).update();
    }

    private static ServiceTravel travel(ResultSet rs, int n) throws SQLException {
        return new ServiceTravel(rs.getObject("service_id", UUID.class), rs.getObject("assignment_id", UUID.class),
            rs.getObject("worker_id", UUID.class), instant(rs, "started_at"), instant(rs, "started_synced_at"),
            position(rs, "start_lat", "start_lng", "start_accuracy_m"), instant(rs, "arrived_at"),
            instant(rs, "arrived_synced_at"), position(rs, "arrival_lat", "arrival_lng", "arrival_accuracy_m"),
            rs.getBigDecimal("gps_km"), rs.getInt("gps_points"), rs.getInt("gps_rejected"), rs.getInt("gps_gaps"),
            rs.getLong("version"));
    }

    private static ServiceTravel.Position position(ResultSet rs, String lat, String lng, String acc) throws SQLException {
        BigDecimal la = rs.getBigDecimal(lat);
        return la == null ? null
            : new ServiceTravel.Position(la.doubleValue(), rs.getBigDecimal(lng).doubleValue(), rs.getBigDecimal(acc).doubleValue());
    }

    private static BigDecimal round(double v, int scale) {
        return BigDecimal.valueOf(v).setScale(scale, java.math.RoundingMode.HALF_UP);
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }
}
