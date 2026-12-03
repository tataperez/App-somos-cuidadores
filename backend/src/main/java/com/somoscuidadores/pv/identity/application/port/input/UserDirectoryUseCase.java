package com.somoscuidadores.pv.identity.application.port.input;

import com.somoscuidadores.pv.identity.domain.model.Permission;
import java.util.List;
import java.util.UUID;

/** Consulta de usuarios para otros módulos (p. ej. a quién avisar en la oficina). */
public interface UserDirectoryUseCase {

    /** Usuarios activos cuyo rol concede ese permiso. */
    List<UUID> activeUsersWith(Permission permission);
}
