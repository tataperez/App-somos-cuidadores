package com.somoscuidadores.pv.workers.application.port.input;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Consulta de trabajadores para otros módulos (p. ej. asignar servicios). */
public interface WorkerDirectoryUseCase {

    Optional<WorkerInfo> find(UUID workerId);

    Optional<WorkerInfo> findByUser(UUID userId);

    Map<UUID, WorkerInfo> findAll(Collection<UUID> workerIds);

    /** @param hasAccess tiene usuario en la app (necesario para recibir y aceptar propuestas) */
    record WorkerInfo(UUID id, String fullName, String phone, boolean active, boolean hasAccess) {
    }
}
