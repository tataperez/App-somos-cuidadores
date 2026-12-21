package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;

/** Tipo de servicio del catálogo (acompañamiento, aseo, noche...) y su grupo (casas, traslados...). */
public record ServiceType(UUID id, String code, String name, boolean active, ServiceCategory category) {

    public ServiceType {
        category = category == null ? ServiceCategory.OTRO : category;
    }

    /** Crea el tipo derivando el código del nombre ("Respiro familiar" → RESPIRO_FAMILIAR). */
    public static ServiceType create(String name, ServiceCategory category) {
        String n = Fields.required(name, "El nombre", 120);
        String code = Normalizer.normalize(n, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
            .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        if (code.length() < 2) {
            throw new InvalidInputException("nombre-invalido", "El nombre del tipo de servicio no es válido.");
        }
        return new ServiceType(UUID.randomUUID(), code.length() > 40 ? code.substring(0, 40) : code, n, true,
            category);
    }

    public ServiceType withName(String newName) {
        return new ServiceType(id, code, Fields.required(newName, "El nombre", 120), active, category);
    }

    public ServiceType withActive(boolean newActive) {
        return new ServiceType(id, code, name, newActive, category);
    }

    public ServiceType withCategory(ServiceCategory newCategory) {
        return new ServiceType(id, code, name, active, newCategory);
    }
}
