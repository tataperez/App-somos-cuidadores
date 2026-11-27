package com.somoscuidadores.pv.identity.application.port.output;

public interface PasswordHasher {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String hash);

    /** Consume el mismo tiempo que una comprobación real; evita revelar si un correo existe. */
    void simulateCheck(String rawPassword);
}
