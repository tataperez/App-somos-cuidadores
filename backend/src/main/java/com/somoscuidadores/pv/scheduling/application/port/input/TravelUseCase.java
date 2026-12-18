package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Desplazamiento del trabajador al servicio (AGENDA_PROPIA): «Iniciar desplazamiento», puntos GPS y «He llegado».
 * El GPS solo se usa entre esos dos pasos y tras aceptar el aviso de geolocalización (art. 90 LOPDGDD).
 */
public interface TravelUseCase {

    /** Versión vigente del aviso: si cambia el texto, se vuelve a pedir la aceptación. */
    String NOTICE_VERSION = "2026-12";

    /** @param occurredAt hora del móvil si se pulsó sin conexión; {@code null} = hora del servidor */
    ServiceTravel start(UUID serviceId, PositionInput position, Instant occurredAt, Actor actor);

    /** Lote de puntos GPS: se filtran por calidad y solo cuentan los fiables. Tras la llegada se ignoran. */
    ServiceTravel addPoints(UUID serviceId, List<PointInput> points, Actor actor);

    ServiceTravel arrive(UUID serviceId, PositionInput position, Instant occurredAt, Actor actor);

    NoticeStatus locationNotice(Actor actor);

    NoticeStatus acceptLocationNotice(Actor actor);

    /** Posición opcional: nula si el móvil no dio permiso o no la tenía. */
    record PositionInput(Double lat, Double lng, Double accuracy) {
        public boolean present() {
            return lat != null && lng != null && accuracy != null;
        }
    }

    record PointInput(Instant at, double lat, double lng, double accuracy) {
    }

    record NoticeStatus(String version, Instant acceptedAt) {
    }
}
