package com.somoscuidadores.pv.identity.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Política de contraseñas: longitud (12–64 caracteres; máximo 72 bytes por el límite de BCrypt) antes que reglas de composición, como recomienda
 * NIST SP 800-63B. Se rechazan contraseñas en blanco o que contienen el propio correo.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 64;
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    public static void validate(String rawPassword, EmailAddress email) {
        if (rawPassword == null || rawPassword.length() < MIN_LENGTH || rawPassword.length() > MAX_LENGTH) {
            throw weak("La contraseña debe tener entre " + MIN_LENGTH + " y " + MAX_LENGTH + " caracteres.");
        }
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw weak("La contraseña es demasiado larga (usa menos caracteres especiales o acentuados).");
        }
        if (rawPassword.isBlank()) {
            throw weak("La contraseña no puede estar formada solo por espacios.");
        }
        String localPart = email.localPart();
        if (localPart.length() >= 4 && rawPassword.toLowerCase(Locale.ROOT).contains(localPart)) {
            throw weak("La contraseña no puede contener tu correo.");
        }
    }

    private static InvalidInputException weak(String message) {
        return new InvalidInputException("contrasena-debil", message);
    }
}
