package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.util.List;
import java.util.UUID;

/** Catálogo de tipos de servicio. */
public interface ManageServiceTypesUseCase {

    List<ServiceType> list(boolean includeInactive);

    ServiceType create(String name, ServiceCategory category, Actor actor);

    ServiceType update(UUID id, String name, Boolean active, ServiceCategory category, Actor actor);
}
