package com.somoscuidadores.pv.billing.application.port.input;

import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Settlement;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.billing.domain.model.SettlementStatus;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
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

    SettlementDetail markPaid(UUID settlementId, long expectedVersion, Actor actor);

    SettlementDetail cancel(UUID settlementId, long expectedVersion, String reason, Actor actor);

    /** CSV para Excel (separador ';', decimales con coma, UTF-8 con BOM). */
    String exportCsv(UUID settlementId);

    record SettlementQuery(Party party, SettlementStatus status, LocalDate from, LocalDate to) {
    }

    record SettlementSummary(Settlement settlement, String partyName, int lines, int linesWithIssues) {
    }

    record SettlementDetail(Settlement settlement, String partyName, List<SettlementLine> lines,
                            List<Adjustment> adjustments) {
    }
}
