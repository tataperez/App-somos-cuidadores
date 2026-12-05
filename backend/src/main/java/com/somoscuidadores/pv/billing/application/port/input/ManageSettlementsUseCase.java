package com.somoscuidadores.pv.billing.application.port.input;

import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Payment;
import com.somoscuidadores.pv.billing.domain.model.Settlement;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.billing.domain.model.SettlementStatus;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Liquidaciones de trabajadores y relaciones de cobro de clientes (permiso LIQUIDACIONES_GESTIONAR). */
public interface ManageSettlementsUseCase {

    List<SettlementSummary> search(SettlementQuery query);

    SettlementDetail get(UUID settlementId);

    /** Borrador con los servicios realizados del periodo que aún no están en otra liquidación activa. */
    SettlementDetail create(Party party, UUID partyId, LocalDate from, LocalDate to, Actor actor);

    /** Vuelve a calcular un borrador (p. ej. tras crear una tarifa o revisar km). */
    SettlementDetail recalculate(UUID settlementId, Actor actor);

    SettlementDetail addAdjustment(UUID settlementId, BigDecimal amount, String reason, Actor actor);

    SettlementDetail approve(UUID settlementId, long expectedVersion, Actor actor);

    /**
     * Registra un pago (cobro recibido del cliente o pago al trabajador), también parcial. Sin importe se paga todo
     * lo pendiente; sin fecha, hoy. Al cubrir el total pasa a PAGADA.
     */
    SettlementDetail registerPayment(UUID settlementId, long expectedVersion, PaymentInput payment, Actor actor);

    /** Cuentas por cobrar: cobros a clientes aprobados con importe pendiente, del más antiguo al más reciente. */
    List<Receivable> receivables(Party party);

    SettlementDetail cancel(UUID settlementId, long expectedVersion, String reason, Actor actor);

    /** CSV para Excel (separador ';', decimales con coma, UTF-8 con BOM). */
    String exportCsv(UUID settlementId);

    record SettlementQuery(Party party, SettlementStatus status, LocalDate from, LocalDate to) {
    }

    record SettlementSummary(Settlement settlement, String partyName, int lines, int linesWithIssues) {
    }

    record SettlementDetail(Settlement settlement, String partyName, List<SettlementLine> lines,
                            List<Adjustment> adjustments, List<Payment> payments) {
    }

    record PaymentInput(BigDecimal amount, LocalDate paidOn, Payment.Method method, String reference) {
    }

    record Receivable(UUID settlementId, UUID partyId, String partyName, LocalDate periodFrom, LocalDate periodTo,
                      BigDecimal total, BigDecimal paid, BigDecimal outstanding, Instant approvedAt) {
    }
}
