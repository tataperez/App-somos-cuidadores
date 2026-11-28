package com.somoscuidadores.pv.shared.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Identificador fiscal español (NIF): DNI, NIE o CIF, con comprobación del carácter de control.
 * Se normaliza a mayúsculas sin espacios ni guiones (p. ej. "12345678-z" → "12345678Z").
 */
public final class SpanishTaxId {

    private static final String DNI_LETTERS = "TRWAGMYFPDXBNJZSQVHLCKE";
    private static final Pattern DNI = Pattern.compile("^\\d{8}[A-Z]$");
    private static final Pattern NIE = Pattern.compile("^[XYZ]\\d{7}[A-Z]$");
    private static final Pattern CIF = Pattern.compile("^[ABCDEFGHJNPQRSUVW]\\d{7}[0-9A-J]$");

    private SpanishTaxId() {
    }

    public enum Kind { DNI, NIE, CIF }

    /** Devuelve el NIF normalizado o lanza {@link InvalidInputException} si no es válido. */
    public static String normalize(String raw) {
        String v = raw == null ? "" : raw.replaceAll("[\\s.-]", "").toUpperCase(Locale.ROOT);
        if (kindOf(v) == null) {
            throw new InvalidInputException("nif-invalido",
                "El DNI/NIE/CIF no es válido. Revisa los números y la letra de control.");
        }
        return v;
    }

    /** Solo personas físicas (DNI o NIE): para trabajadores. */
    public static String normalizePerson(String raw) {
        String v = normalize(raw);
        if (kindOf(v) == Kind.CIF) {
            throw new InvalidInputException("nif-invalido", "Para una persona, indica un DNI o NIE (no un CIF).");
        }
        return v;
    }

    public static Kind kindOf(String v) {
        if (DNI.matcher(v).matches()) {
            return dniLetterOk(v.substring(0, 8), v.charAt(8)) ? Kind.DNI : null;
        }
        if (NIE.matcher(v).matches()) {
            String digits = "XYZ".indexOf(v.charAt(0)) + v.substring(1, 8);
            return dniLetterOk(digits, v.charAt(8)) ? Kind.NIE : null;
        }
        if (CIF.matcher(v).matches()) {
            return cifControlOk(v) ? Kind.CIF : null;
        }
        return null;
    }

    private static boolean dniLetterOk(String digits, char letter) {
        return DNI_LETTERS.charAt(Integer.parseInt(digits) % 23) == letter;
    }

    private static boolean cifControlOk(String v) {
        int sum = 0;
        for (int i = 1; i <= 7; i++) {
            int d = v.charAt(i) - '0';
            if (i % 2 == 0) {
                sum += d;
            } else {
                int doubled = d * 2;
                sum += doubled / 10 + doubled % 10;
            }
        }
        int control = (10 - sum % 10) % 10;
        char c = v.charAt(8);
        char first = v.charAt(0);
        boolean letterOnly = "KPQRSNW".indexOf(first) >= 0;
        boolean digitOnly = "ABEH".indexOf(first) >= 0;
        boolean asLetter = c == "JABCDEFGHI".charAt(control);
        boolean asDigit = c == (char) ('0' + control);
        if (letterOnly) {
            return asLetter;
        }
        if (digitOnly) {
            return asDigit;
        }
        return asLetter || asDigit;
    }
}
