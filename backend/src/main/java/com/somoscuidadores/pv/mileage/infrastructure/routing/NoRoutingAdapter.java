package com.somoscuidadores.pv.mileage.infrastructure.routing;

import com.somoscuidadores.pv.mileage.application.port.output.RoutingPort;
import com.somoscuidadores.pv.mileage.domain.model.Route;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Sin proveedor de mapas ({@code app.routing.provider=none}, valor por defecto). La agenda usa el margen fijo y los
 * km de desplazamiento quedan pendientes de entrada manual. Un adaptador real (p. ej. Google Routes) se añadirá en
 * este paquete con otro valor de {@code app.routing.provider}, sin tocar el resto de la aplicación.
 */
@Component
@ConditionalOnProperty(name = "app.routing.provider", havingValue = "none", matchIfMissing = true)
class NoRoutingAdapter implements RoutingPort {

    @Override
    public Optional<Route> route(String originAddress, String destinationAddress) {
        return Optional.empty();
    }

    @Override
    public String name() {
        return "ninguno";
    }
}
