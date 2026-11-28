package com.somoscuidadores.pv.billing.application.port.output;

import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementQuery;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementSummary;
import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.domain.model.Party;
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
}
