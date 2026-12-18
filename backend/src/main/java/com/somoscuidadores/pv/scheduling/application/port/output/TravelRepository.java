package com.somoscuidadores.pv.scheduling.application.port.output;

import com.somoscuidadores.pv.scheduling.domain.model.GpsTrack;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Desplazamientos, sus puntos GPS aceptados y la constancia del aviso de geolocalización. */
public interface TravelRepository {

    Optional<ServiceTravel> find(UUID serviceId);

    void insert(ServiceTravel travel);

    void update(ServiceTravel travel, long expectedVersion);

    void insertPoints(UUID serviceId, List<GpsTrack.Point> points);

    Optional<GpsTrack.Point> lastPoint(UUID serviceId);

    Optional<Instant> noticeAcceptedAt(UUID workerId, String noticeVersion);

    void acceptNotice(UUID workerId, String noticeVersion, Instant at);
}
