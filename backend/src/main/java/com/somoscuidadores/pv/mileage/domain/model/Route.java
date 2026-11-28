package com.somoscuidadores.pv.mileage.domain.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;

/** Resultado de un proveedor de rutas: distancia por carretera y tiempo estimado. */
public record Route(BigDecimal km, Duration duration, String provider) {

    public Route {
        Objects.requireNonNull(km);
        Objects.requireNonNull(duration);
        Objects.requireNonNull(provider);
    }
}
