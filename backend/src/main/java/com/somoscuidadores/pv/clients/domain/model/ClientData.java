package com.somoscuidadores.pv.clients.domain.model;

import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.util.Map;

/** Datos editables de un cliente (quien contrata y paga), ya normalizados y validados. */
public record ClientData(
        String fullName,
        String taxId,
        String email,
        String phone,
        String billingAddress,
        String notes) {

    public static ClientData of(String fullName, String taxId, String email, String phone, String billingAddress,
                                String notes) {
        return new ClientData(
            Fields.required(fullName, "El nombre", 200),
            Fields.optionalTaxId(taxId),
            Fields.optionalEmail(email),
            Fields.optionalPhone(phone),
            Fields.optional(billingAddress, "La dirección de facturación", 300),
            Fields.optional(notes, "Las notas", 2000));
    }

    public Map<String, Object> auditFields() {
        return Changes.fields("nombre", fullName, "nif", taxId, "email", email, "telefono", phone,
            "direccionFacturacion", billingAddress, "notas", notes);
    }
}
