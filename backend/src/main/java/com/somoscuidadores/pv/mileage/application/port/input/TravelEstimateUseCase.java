package com.somoscuidadores.pv.mileage.application.port.input;

import java.time.Duration;
import java.util.Optional;

/** Tiempo de viaje entre dos direcciones, para la agenda. Vacío si no hay proveedor o ha fallado. */
public interface TravelEstimateUseCase {

    Optional<Duration> travelTime(String originAddress, String destinationAddress);
}
