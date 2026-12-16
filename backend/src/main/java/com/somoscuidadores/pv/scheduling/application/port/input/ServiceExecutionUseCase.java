package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageServicesUseCase.ServiceDetail;
import com.somoscuidadores.pv.scheduling.application.port.input.WorkerAgendaUseCase.AgendaItem;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Horas reales. El trabajador ficha entrada y salida de sus servicios (AGENDA_PROPIA); la oficina registra o corrige
 * las horas con motivo (SERVICIOS_GESTIONAR). Al completarse, se dan de alta los km del servicio.
 */
public interface ServiceExecutionUseCase {

    /** @param occurredAt hora guardada en el móvil si se fichó sin conexión; {@code null} = hora del servidor */
    AgendaItem checkIn(UUID serviceId, Instant occurredAt, Actor actor);

    /**
     * Finaliza el servicio (queda REALIZADO) y avisa a la oficina y, si lo pidió, al cliente.
     * {@code serviceKm}: km recorridos durante el servicio (acompañamientos, recados), opcional.
     * @param occurredAt hora guardada en el móvil si se finalizó sin conexión; {@code null} = hora del servidor
     */
    AgendaItem checkOut(UUID serviceId, String note, BigDecimal serviceKm, Instant occurredAt, Actor actor);

    ServiceDetail recordByOffice(UUID serviceId, ExecutionInput input, Actor actor);

    /** Horas de reloj en Europe/Madrid; si la salida es anterior a la entrada, termina al día siguiente. */
    record ExecutionInput(LocalDate date, LocalTime startTime, LocalTime endTime, String note, BigDecimal serviceKm,
                          String reason) {
    }
}
