package com.somoscuidadores.pv.shared.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Identificación de una persona o empresa: DNI, NIE o CIF españoles, o cualquier otro documento (pasaporte, cédula,
 * documento extranjero...). Se normaliza a mayúsculas sin espacios, puntos ni guiones.
 *
 * <p>Si tiene la forma de un DNI, NIE o CIF, se comprueba su carácter de control (así se detectan errores al
 * escribirlo). Cualquier otro documento se acepta si tiene entre 5 y 20 letras o números y al menos un número.
 */
public final class IdentityDocument {

    private static final Pattern SPANISH_SHAPE =
        Pattern.compile("^(\\d{8}[A-Z]|[XYZ]\\d{7}[A-Z]|[ABCDEFGHJNPQRSUVW]\\d{7}[0-9A-J])$");
    private static final Pattern OTHER = Pattern.compile("^(?=.*\\d)[A-Z0-9]{5,20}$");

    private IdentityDocument() {
    }

    /** Devuelve la identificación normalizada o lanza {@link InvalidInputException} si no es válida. */
    public static String normalize(String raw) {
        String v = raw == null ? "" : raw.replaceAll("[\\s.-]", "").toUpperCase(Locale.ROOT);
        if (SPANISH_SHAPE.matcher(v).matches()) {
            if (SpanishTaxId.kindOf(v) == null) {
                throw new InvalidInputException("nif-invalido",
                    "Parece un DNI/NIE/CIF español, pero la letra o el dígito de control no cuadra. Revísalo.");
            }
            return v;
        }
        if (!OTHER.matcher(v).matches()) {
            throw new InvalidInputException("nif-invalido",
                "La identificación no es válida: usa entre 5 y 20 letras o números (DNI, NIE, pasaporte, cédula...).");
        }
        return v;
    }

    /** Para personas (trabajadores): como {@link #normalize} pero sin CIF de empresa. */
    public static String normalizePerson(String raw) {
        String v = normalize(raw);
        if (SpanishTaxId.kindOf(v) == SpanishTaxId.Kind.CIF) {
            throw new InvalidInputException("nif-invalido",
                "Eso es un CIF de empresa: para una persona, indica su DNI, NIE, pasaporte u otro documento.");
        }
        return v;
    }
}
