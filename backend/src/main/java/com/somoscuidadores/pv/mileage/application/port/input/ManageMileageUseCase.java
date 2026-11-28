package com.somoscuidadores.pv.mileage.application.port.input;

import com.somoscuidadores.pv.mileage.domain.model.MileageRecord;
import com.somoscuidadores.pv.mileage.domain.model.MileageStatus;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Revisión de kilómetros por la oficina. Autorizar km requiere KILOMETROS_AUTORIZAR. */
public interface ManageMileageUseCase {

    List<MileageView> search(MileageQuery query);

    /** Fija los km que cuentan (corrección del cálculo o entrada manual), con motivo. */
    MileageView authorize(UUID recordId, long expectedVersion, BigDecimal km, String reason, Actor actor);

    /** Marca si estos km se cobran al cliente. */
    MileageView setBillable(UUID recordId, long expectedVersion, boolean billable, Actor actor);

    /** Vuelve a pedir la ruta al proveedor (solo si aún no hay km calculados). */
    MileageView recalculate(UUID recordId, Actor actor);

    record MileageQuery(LocalDate from, LocalDate to, UUID serviceId, UUID workerId, MileageStatus status) {
    }

    record MileageView(MileageRecord record, Instant serviceStart, String workerName, String recipientName,
                       String typeName) {
    }
}
