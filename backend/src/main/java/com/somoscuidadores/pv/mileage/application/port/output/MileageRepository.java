package com.somoscuidadores.pv.mileage.application.port.output;

import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageQuery;
import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageView;
import com.somoscuidadores.pv.mileage.domain.model.MileageKind;
import com.somoscuidadores.pv.mileage.domain.model.MileageRecord;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MileageRepository {

    Optional<MileageRecord> findById(UUID id);

    Optional<MileageRecord> find(UUID assignmentId, MileageKind kind);

    void insert(MileageRecord record);

    /** Bloqueo optimista: si la versión no coincide, {@code OptimisticLockingFailureException}. */
    void update(MileageRecord record, long expectedVersion);

    List<MileageView> search(MileageQuery query);

    Optional<MileageView> view(UUID id);

    java.util.Map<UUID, com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm> totals(
        java.util.Collection<UUID> serviceIds);
}
