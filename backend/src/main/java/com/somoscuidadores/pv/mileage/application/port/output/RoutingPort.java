package com.somoscuidadores.pv.mileage.application.port.output;

import com.somoscuidadores.pv.mileage.domain.model.Route;
import java.util.Optional;

/**
 * Proveedor de rutas (Google Routes, OpenRouteService...). La clave de API vive solo en el backend.
 * <ul>
 *   <li>{@code Optional.empty()}: no hay proveedor configurado (o no encuentra ruta).</li>
 *   <li>{@link RoutingUnavailableException}: el proveedor ha fallado (caída, cuota, tiempo de espera).</li>
 * </ul>
 * En ambos casos la aplicación sigue funcionando: margen fijo para la agenda y km pendientes de entrada manual.
 */
public interface RoutingPort {

    Optional<Route> route(String originAddress, String destinationAddress);

    /** Nombre del proveedor para mostrarlo (p. ej. "ninguno", "google-routes"). */
    String name();

    class RoutingUnavailableException extends RuntimeException {

        public RoutingUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
