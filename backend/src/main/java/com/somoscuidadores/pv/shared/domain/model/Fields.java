package com.somoscuidadores.pv.shared.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.util.Locale;
import java.util.regex.Pattern;

/** Normalización y validación de campos de texto comunes (nombres, correos, teléfonos, notas). */
public final class Fields {

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern PHONE = Pattern.compile("^\\+?\\d{9,15}$");

    private Fields() {
    }

    /** Texto obligatorio, recortado, con longitud máxima. */
    public static String required(String value, String fieldLabel, int max) {
        String v = value == null ? "" : value.strip();
        if (v.isEmpty()) {
            throw new InvalidInputException("campo-obligatorio", fieldLabel + " es obligatorio.");
        }
        return checkMax(v, fieldLabel, max);
    }

    /** Texto opcional: cadena vacía o solo espacios se guarda como {@code null}. */
    public static String optional(String value, String fieldLabel, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return checkMax(value.strip(), fieldLabel, max);
    }

    public static String optionalEmail(String value) {
        String v = optional(value, "El correo electrónico", 254);
        if (v == null) {
            return null;
        }
        v = v.toLowerCase(Locale.ROOT);
        if (!EMAIL.matcher(v).matches()) {
            throw new InvalidInputException("email-invalido", "El correo electrónico no es válido.");
        }
        return v;
    }

    /** Teléfono: se eliminan espacios, puntos, guiones y paréntesis; 9 a 15 dígitos con prefijo + opcional. */
    public static String optionalPhone(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.replaceAll("[\\s.()-]", "");
        if (!PHONE.matcher(v).matches()) {
            throw new InvalidInputException("telefono-invalido",
                "El teléfono no es válido (9 a 15 dígitos, con prefijo internacional opcional).");
        }
        return v;
    }

    public static String optionalTaxId(String value) {
        return value == null || value.isBlank() ? null : IdentityDocument.normalize(value);
    }

    private static String checkMax(String v, String fieldLabel, int max) {
        if (v.length() > max) {
            throw new InvalidInputException("campo-demasiado-largo",
                fieldLabel + " no puede superar " + max + " caracteres.");
        }
        return v;
    }
}
