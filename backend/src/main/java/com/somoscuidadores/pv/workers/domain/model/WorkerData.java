package com.somoscuidadores.pv.workers.domain.model;

import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.shared.domain.model.IdentityDocument;
import java.util.Map;

/** Datos editables de la ficha del trabajador, ya normalizados y validados. */
public record WorkerData(
        String fullName,
        String taxId,
        String email,
        String phone,
        String address,
        String city,
        String notes) {

    public static WorkerData of(String fullName, String taxId, String email, String phone, String address,
                                String city, String notes) {
        if (taxId == null || taxId.isBlank()) {
            throw new com.somoscuidadores.pv.shared.domain.exception.InvalidInputException(
                "campo-obligatorio", "La identificación es obligatoria.");
        }
        return new WorkerData(
            Fields.required(fullName, "El nombre", 200),
            IdentityDocument.normalizePerson(taxId),
            Fields.optionalEmail(email),
            Fields.optionalPhone(phone),
            Fields.optional(address, "La dirección", 300),
            Fields.optional(city, "La localidad", 100),
            Fields.optional(notes, "Las notas", 2000));
    }

    public Map<String, Object> auditFields() {
        return Changes.fields("nombre", fullName, "nif", taxId, "email", email, "telefono", phone,
            "direccion", address, "localidad", city, "notas", notes);
    }
}
