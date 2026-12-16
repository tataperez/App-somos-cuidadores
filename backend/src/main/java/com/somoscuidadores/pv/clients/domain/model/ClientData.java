package com.somoscuidadores.pv.clients.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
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
        String notes,
        /** Consentimiento expreso para recibir un correo al finalizar cada servicio (desactivado por defecto). */
        boolean notifyCompletionEmail) {

    public static ClientData of(String fullName, String taxId, String email, String phone, String billingAddress,
                                String notes, boolean notifyCompletionEmail) {
        String normalizedEmail = Fields.optionalEmail(email);
        if (notifyCompletionEmail && normalizedEmail == null) {
            throw new InvalidInputException("email-obligatorio-para-avisos",
                "Para avisar al cliente por correo, indica su correo electrónico.");
        }
        return new ClientData(
            Fields.required(fullName, "El nombre", 200),
            Fields.optionalTaxId(taxId),
            normalizedEmail,
            Fields.optionalPhone(phone),
            Fields.optional(billingAddress, "La dirección de facturación", 300),
            Fields.optional(notes, "Las notas", 2000),
            notifyCompletionEmail);
    }

    public Map<String, Object> auditFields() {
        return Changes.fields("nombre", fullName, "nif", taxId, "email", email, "telefono", phone,
            "direccionFacturacion", billingAddress, "notas", notes, "avisoFinalizacionCorreo", notifyCompletionEmail);
    }
}
