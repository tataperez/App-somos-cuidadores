package com.somoscuidadores.pv.billing.application.port.input;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Km de cada trabajador por día (servicios realizados) y su importe con la tarifa por km vigente: lo que se le paga
 * y lo que se cobra al cliente. Solo cuentan los km revisados (autorizados o calculados por mapas); los declarados
 * aún sin revisar se muestran aparte, con el importe que tendrían si se aprueban tal cual.
 */
public interface DailyKmQuery {

    List<DayKm> daily(LocalDate from, LocalDate to, UUID workerId);

    /**
     * @param recordedKm        km recorridos (revisados o no)
     * @param payableKm         km que cuentan para pagar a la trabajadora
     * @param workerAmount      payableKm × su tarifa por km
     * @param billableKm        km que cuentan para cobrar al cliente
     * @param clientAmount      billableKm × tarifa por km del cliente
     * @param pendingRecords    registros de km por revisar
     * @param pendingWorkerAmount importe para la trabajadora de los km declarados por revisar, si se aprueban tal cual
     * @param pendingClientAmount importe al cliente de los km declarados por revisar, si se aprueban tal cual
     * @param missingRate       algún servicio de ese día no tiene tarifa vigente (su importe no se ha podido calcular)
     */
    record DayKm(LocalDate day, UUID workerId, String workerName, int services, BigDecimal recordedKm,
                 BigDecimal payableKm, BigDecimal workerAmount, BigDecimal billableKm, BigDecimal clientAmount,
                 int pendingRecords, BigDecimal pendingWorkerAmount, BigDecimal pendingClientAmount,
                 boolean missingRate) {
    }
}
