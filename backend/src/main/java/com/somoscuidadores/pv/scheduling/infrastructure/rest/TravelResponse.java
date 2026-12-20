package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import java.time.Instant;

/** Desplazamiento de un servicio: horas de salida y de llegada. */
record TravelResponse(Instant startedAt, Instant startedSyncedAt, Instant arrivedAt, Instant arrivedSyncedAt,
                      Long travelMinutes) {

    static TravelResponse from(ServiceTravel t) {
        return t == null ? null : new TravelResponse(t.startedAt(), t.startedSyncedAt(), t.arrivedAt(),
            t.arrivedSyncedAt(), t.travelMinutes());
    }
}
