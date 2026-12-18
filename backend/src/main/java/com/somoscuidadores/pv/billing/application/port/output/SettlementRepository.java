package com.somoscuidadores.pv.billing.application.port.output;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementQuery;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementSummary;
import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Payment;
import com.somoscuidadores.pv.billing.domain.model.Settlement;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface SettlementRepository {

    List<SettlementSummary> search(SettlementQuery query);

    Optional<Settlement> findById(UUID id);

    /** SELECT ... FOR UPDATE: serializa cambios simultáneos de la misma liquidación. */
    Optional<Settlement> lockById(UUID id);

    void insert(Settlement settlement);

    void update(Settlement settlement, long expectedVersion);

    List<SettlementLine> lines(UUID settlementId);

    /** Inserta líneas; si un servicio ya está en otra liquidación activa: {@code ServiceAlreadySettledException}. */
    void insertLines(List<SettlementLine> lines);

    void deleteLines(UUID settlementId);

    /** Libera los servicios de una liquidación anulada. */
    void deactivateLines(UUID settlementId);

    List<Adjustment> adjustments(UUID settlementId);

    void insertAdjustment(Adjustment adjustment);

    /** De esos servicios, los que ya están en una liquidación activa de ese tipo (sin contar {@code exclude}). */
    Set<UUID> settledServiceIds(Collection<UUID> serviceIds, Party party, UUID exclude);

    String partyName(Party party, UUID partyId);

    // ------------------------------------------------------------------ pagos

    void insertPayment(Payment payment);

    List<Payment> payments(UUID settlementId);

    /** Liquidaciones APROBADAS con importe pendiente (las más antiguas primero). */
    List<com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.Receivable> receivables(
        Party party);

    /** Pagos registrados con fecha en [from, to]. */
    List<PaymentRow> paymentsBetween(java.time.LocalDate from, java.time.LocalDate to);

    record PaymentRow(Party party, java.time.LocalDate paidOn, java.math.BigDecimal amount) {
    }

    // ------------------------------------------------------------------ líneas vigentes (detalle e informes)

    /** Líneas activas (en liquidaciones no anuladas) de esos servicios, con el estado de su liquidación. */
    List<ActiveLine> activeLines(Collection<UUID> serviceIds);

    record ActiveLine(SettlementLine line, com.somoscuidadores.pv.billing.domain.model.SettlementStatus status) {
    }

    // ------------------------------------------------------------------ liquidación por servicio

    /** Marca la liquidación como de un único servicio. */
    void markForService(UUID settlementId, UUID serviceId);

    /** El servicio de una liquidación por servicio (vacío si es por periodo). */
    Optional<UUID> serviceOf(UUID settlementId);

    boolean isManual(UUID settlementId);

    void markManual(UUID settlementId);

    /** Quién hizo cada ajuste (nombre y correo), por id de ajuste. */
    java.util.Map<UUID, String> adjustmentAuthors(UUID settlementId);

    /** Totales por trabajador de las liquidaciones no anuladas cuyo periodo toca [from, to]. */
    List<com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.WorkerTotals> workerTotals(java.time.LocalDate from, java.time.LocalDate to);

}
