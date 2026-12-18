package com.somoscuidadores.pv.billing.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
import java.util.Optional;

/** La tarifa vigente del propio trabajador (AGENDA_PROPIA), para valorar los servicios que se le ofrecen. */
public interface MyRateQuery {

    Optional<MyRate> myRate(Actor actor);

    /** @param ownRate tarifa propia del trabajador (si no, la general de trabajadores) */
    record MyRate(BigDecimal hourlyAmount, BigDecimal weekendHourlyAmount, BigDecimal perKmAmount, BigDecimal nightPct,
                  BigDecimal holidayPct, boolean ownRate) {
    }
}
