package com.somoscuidadores.pv.billing.application.port.input;

import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.billing.domain.model.SettlementStatus;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Detalle del cálculo de un servicio: lo que se cobra al cliente y lo que se paga al trabajador, por separado
 * (permiso LIQUIDACIONES_GESTIONAR). Si ya está en una liquidación se muestra la instantánea guardada; si no, el
 * cálculo provisional con las tarifas vigentes.
 */
public interface ServiceBillingQuery {

    ServiceBilling forService(UUID serviceId);

    /**
     * @param completed false si aún no está REALIZADO (sin horas reales): no hay cálculo
     * @param margin    cliente − trabajador (null si falta alguno)
     */
    record ServiceBilling(UUID serviceId, boolean completed, PartyBilling client, PartyBilling worker,
                          BigDecimal margin) {
    }

    /**
     * @param settled         true si sale de una liquidación (cifras fijadas al aprobarla)
     * @param settlementId    liquidación en la que está (null si es provisional)
     */
    record PartyBilling(boolean settled, UUID settlementId, SettlementStatus settlementStatus, SettlementLine line) {
    }
}
