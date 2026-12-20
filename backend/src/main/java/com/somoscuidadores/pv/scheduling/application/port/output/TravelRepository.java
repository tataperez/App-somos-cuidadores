package com.somoscuidadores.pv.scheduling.application.port.output;

import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import java.util.Optional;
import java.util.UUID;

/** Desplazamientos a los servicios (horas de salida y de llegada). */
public interface TravelRepository {

    Optional<ServiceTravel> find(UUID serviceId);

    void insert(ServiceTravel travel);

    void update(ServiceTravel travel, long expectedVersion);
}
