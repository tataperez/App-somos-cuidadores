package com.somoscuidadores.pv.mileage.application.port.input;

import java.math.BigDecimal;
import java.util.UUID;

/** Alta de kilómetros al terminar un servicio (lo invoca scheduling). Idempotente por asignación y tipo. */
public interface RecordMileageUseCase {

    /** Desplazamiento desde el servicio anterior del mismo día: se intenta calcular por mapas. */
    void recordTravel(UUID assignmentId, UUID serviceId, UUID workerId, String originAddress,
                      String destinationAddress);

    /** Km que el trabajador declara haber hecho durante el servicio (quedan pendientes de autorizar). */
    void declareServiceKm(UUID assignmentId, UUID serviceId, UUID workerId, BigDecimal km);
}
