package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.time.Instant;
import java.util.UUID;

/**
 * Desplazamiento del trabajador al servicio (AGENDA_PROPIA): «Iniciar desplazamiento» y «He llegado».
 * Solo se registran las horas: la app no usa ni guarda la ubicación.
 */
public interface TravelUseCase {

    /** @param occurredAt hora del móvil si se pulsó sin conexión; {@code null} = hora del servidor */
    ServiceTravel start(UUID serviceId, Instant occurredAt, Actor actor);

    ServiceTravel arrive(UUID serviceId, Instant occurredAt, Actor actor);
}
