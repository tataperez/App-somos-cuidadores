package com.somoscuidadores.pv.workers.application.usecase;

import java.security.SecureRandom;

/**
 * Contraseña provisional para el correo de bienvenida: 14 caracteres en grupos (fácil de copiar o dictar), sin
 * caracteres que se confunden (0/O, 1/l/I). Cumple la política de contraseñas y la persona debe cambiarla al entrar.
 */
final class ProvisionalPassword {

    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private ProvisionalPassword() {
    }

    static String generate() {
        StringBuilder sb = new StringBuilder(14);
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) {
                sb.append('-');
            }
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
