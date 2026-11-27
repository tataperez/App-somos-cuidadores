package com.somoscuidadores.pv.identity.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.util.Locale;
import java.util.regex.Pattern;

/** Correo normalizado (sin espacios, en minúsculas): es la clave de inicio de sesión. */
public record EmailAddress(String value) {

    private static final Pattern SHAPE = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    public EmailAddress {
        value = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (value.length() > 254 || !SHAPE.matcher(value).matches()) {
            throw new InvalidInputException("email-invalido", "El correo electrónico no es válido.");
        }
    }

    public String localPart() {
        return value.substring(0, value.indexOf('@'));
    }

    @Override
    public String toString() {
        return value;
    }
}
