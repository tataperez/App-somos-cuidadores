package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Desplazamiento de un servicio. {@code gpsKm} es un control (no lo que se paga); {@code gpsGaps} &gt; 0 indica
 * tramos sin señal en los que los km GPS pueden quedarse cortos. Las coordenadas de inicio y llegada solo las ve
 * la oficina y el propio trabajador.
 */
record TravelResponse(Instant startedAt, Instant startedSyncedAt, Instant arrivedAt, Instant arrivedSyncedAt,
                      Long travelMinutes, BigDecimal gpsKm, int gpsPoints, int gpsRejected, int gpsGaps,
                      Double startLat, Double startLng, Double arrivalLat, Double arrivalLng) {

    static TravelResponse from(ServiceTravel t) {
        if (t == null) {
            return null;
        }
        return new TravelResponse(t.startedAt(), t.startedSyncedAt(), t.arrivedAt(), t.arrivedSyncedAt(),
            t.travelMinutes(), t.gpsKm(), t.gpsPoints(), t.gpsRejected(), t.gpsGaps(),
            t.start() == null ? null : t.start().lat(), t.start() == null ? null : t.start().lng(),
            t.arrival() == null ? null : t.arrival().lat(), t.arrival() == null ? null : t.arrival().lng());
    }
}
