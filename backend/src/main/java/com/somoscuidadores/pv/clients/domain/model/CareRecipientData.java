package com.somoscuidadores.pv.clients.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.shared.domain.model.SpanishProvince;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/**
 * Datos de la persona atendida. {@code careNotes} es un dato de salud (RGPD art. 9): en la auditoría
 * solo se registra que cambió, nunca su contenido.
 */
public record CareRecipientData(
        String fullName,
        LocalDate birthDate,
        String phone,
        String address,
        String postalCode,
        String city,
        String careNotes) {

    public static final Set<String> SENSITIVE_FIELDS = Set.of("notasCuidado");

    public static CareRecipientData of(String fullName, LocalDate birthDate, String phone, String address,
                                       String postalCode, String city, String careNotes, LocalDate today) {
        if (birthDate != null && (birthDate.isAfter(today) || birthDate.isBefore(LocalDate.of(1900, 1, 2)))) {
            throw new InvalidInputException("fecha-nacimiento-invalida", "La fecha de nacimiento no es válida.");
        }
        String cp = Fields.optional(postalCode, "El código postal", 10);
        if (cp != null && !cp.matches("\\d{5}")) {
            throw new InvalidInputException("codigo-postal-invalido", "El código postal debe tener 5 dígitos.");
        }
        if (cp != null && SpanishProvince.ofPostalCode(cp).isEmpty()) {
            throw new InvalidInputException("codigo-postal-invalido",
                "El código postal no corresponde a ninguna provincia española (debe empezar entre 01 y 52).");
        }
        return new CareRecipientData(
            Fields.required(fullName, "El nombre", 200),
            birthDate,
            Fields.optionalPhone(phone),
            Fields.required(address, "La dirección del servicio", 300),
            cp,
            Fields.optional(city, "La localidad", 100),
            Fields.optional(careNotes, "Las notas de cuidado", 4000));
    }

    public Map<String, Object> auditFields() {
        return Changes.fields("nombre", fullName, "fechaNacimiento", birthDate, "telefono", phone,
            "direccion", address, "codigoPostal", postalCode, "localidad", city, "notasCuidado", careNotes);
    }
}
