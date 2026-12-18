package com.somoscuidadores.pv.billing.application.port.input;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.PaymentInput;
import com.somoscuidadores.pv.billing.domain.model.Payment;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Liquidación del trabajador de un servicio realizado (permiso LIQUIDACIONES_GESTIONAR; un trabajador nunca puede
 * cambiarla). Se apoya en las liquidaciones existentes: una por servicio, con la tarifa copiada al calcular.
 * <ul>
 *   <li>Calcular automáticamente: horas reales (laborables, fin de semana/festivo, nocturnas) y km que cuentan, con
 *       la tarifa vigente del trabajador y tipo de servicio.</li>
 *   <li>Importe manual: fija el importe final con motivo; el cálculo original se conserva y la diferencia queda
 *       registrada como ajuste (quién y cuándo).</li>
 *   <li>Confirmar no es pagar: el pago es una acción aparte, con fecha y referencia.</li>
 * </ul>
 */
public interface WorkerServiceSettlementUseCase {

    WorkerSettlementView view(UUID serviceId);

    WorkerSettlementView calculate(UUID serviceId, Actor actor);

    /** Si aún no hay liquidación la crea con el cálculo automático y fija el importe final sobre ella. */
    WorkerSettlementView setFinalAmount(UUID serviceId, BigDecimal finalAmount, String reason, Actor actor);

    WorkerSettlementView recalculate(UUID serviceId, Actor actor);

    WorkerSettlementView confirm(UUID serviceId, long expectedVersion, Actor actor);

    WorkerSettlementView pay(UUID serviceId, long expectedVersion, PaymentInput payment, Actor actor);

    WorkerSettlementView cancel(UUID serviceId, long expectedVersion, String reason, Actor actor);

    /** PENDIENTE: sin liquidación; CALCULADA: borrador; CONFIRMADA: aprobada sin pagar del todo; PAGADA. */
    enum State { PENDIENTE, CALCULADA, CONFIRMADA, PAGADA }

    /**
     * @param completed        false si el servicio aún no está realizado (no se puede liquidar)
     * @param perService       la liquidación es solo de este servicio; si es false y hay liquidación, el servicio va
     *                         dentro de una liquidación por periodo y se gestiona desde ella
     * @param line             cálculo guardado (con la tarifa copiada) o, si no hay liquidación, el provisional
     * @param calculatedAmount importe calculado automáticamente
     * @param finalAmount      importe final a pagar (calculado + ajustes)
     * @param difference       final − calculado
     * @param manual           el importe final lo fijó la administración
     */
    record WorkerSettlementView(UUID serviceId, boolean completed, State state, UUID settlementId, Long version,
                                boolean perService, String workerName, SettlementLine line,
                                BigDecimal calculatedAmount, BigDecimal finalAmount, BigDecimal difference,
                                boolean manual, BigDecimal paid, BigDecimal outstanding, Instant approvedAt,
                                Instant paidAt, List<Change> changes, List<Payment> payments) {
    }

    /** Cambio del importe (ajuste): cuánto, por qué, quién y cuándo. */
    record Change(BigDecimal amount, String reason, String by, Instant at) {
    }
}
