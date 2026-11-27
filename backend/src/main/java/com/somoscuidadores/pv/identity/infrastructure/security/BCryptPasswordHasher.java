package com.somoscuidadores.pv.identity.infrastructure.security;

import com.somoscuidadores.pv.identity.application.port.output.PasswordHasher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
class BCryptPasswordHasher implements PasswordHasher {

    private final BCryptPasswordEncoder encoder;
    private final String dummyHash;

    BCryptPasswordHasher(@Value("${app.security.bcrypt-strength:12}") int strength) {
        this.encoder = new BCryptPasswordEncoder(strength);
        this.dummyHash = encoder.encode("contrasena-de-relleno-para-igualar-tiempos");
    }

    @Override
    public String hash(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String hash) {
        if (!fitsBcrypt(rawPassword)) {
            simulateCheck("");
            return false; // ninguna contraseña válida supera 72 bytes
        }
        return encoder.matches(rawPassword, hash);
    }

    @Override
    public void simulateCheck(String rawPassword) {
        encoder.matches(fitsBcrypt(rawPassword) ? rawPassword : "", dummyHash);
    }

    /** BCrypt solo admite 72 bytes; Spring Security lanza una excepción si se supera. */
    private static boolean fitsBcrypt(String raw) {
        return raw != null && raw.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72;
    }
}
