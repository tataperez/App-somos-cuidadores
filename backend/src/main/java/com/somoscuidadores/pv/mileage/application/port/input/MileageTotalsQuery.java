package com.somoscuidadores.pv.mileage.application.port.input;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Km que cuentan por servicio, para cobrar al cliente y pagar al trabajador (Fase 8). */
public interface MileageTotalsQuery {

    /** Servicios sin registros de km no aparecen en el resultado (equivalen a 0 km). */
    Map<UUID, ServiceKm> totals(Collection<UUID> serviceIds);

    /**
     * @param billableKm     km que se cobran al cliente (autorizados o calculados)
     * @param payableKm      km que se pagan al trabajador
     * @param pendingBillable registros que se cobrarían pero aún están por revisar (sin km que cuenten)
     * @param pendingPayable  registros que se pagarían pero aún están por revisar
     * @param recordedKm     km recorridos según lo mejor que se sabe (autorizados, por mapas o declarados), revisados
     *                       o no
     * @param pendingPayableKm km declarados en registros que se pagarían pero aún están por revisar
     * @param pendingBillableKm km declarados en registros que se cobrarían pero aún están por revisar
     */
    record ServiceKm(BigDecimal billableKm, BigDecimal payableKm, int pendingBillable, int pendingPayable,
                     BigDecimal recordedKm, BigDecimal pendingPayableKm, BigDecimal pendingBillableKm) {

        public ServiceKm(BigDecimal billableKm, BigDecimal payableKm, int pendingBillable, int pendingPayable) {
            this(billableKm, payableKm, pendingBillable, pendingPayable, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO);
        }
    }
}
