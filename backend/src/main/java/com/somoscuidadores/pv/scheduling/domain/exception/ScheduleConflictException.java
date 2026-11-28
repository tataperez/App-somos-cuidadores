package com.somoscuidadores.pv.scheduling.domain.exception;

import com.somoscuidadores.pv.shared.domain.exception.ConflictException;
import java.util.List;
import java.util.Map;

/** El trabajador no puede hacer el servicio: se solapa con otro, no le da tiempo a desplazarse o está de ausencia. */
public class ScheduleConflictException extends ConflictException {

    public ScheduleConflictException(String workerName, List<String> reasons) {
        super("conflicto-agenda", workerName + " no puede hacer este servicio: " + String.join(" ", reasons),
            Map.of("trabajador", workerName, "conflictos", List.copyOf(reasons)));
    }
}
