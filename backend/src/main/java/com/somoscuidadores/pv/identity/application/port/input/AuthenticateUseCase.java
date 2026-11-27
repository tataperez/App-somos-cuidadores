package com.somoscuidadores.pv.identity.application.port.input;

/** Inicio de sesión, renovación (rotación del refresh token) y cierre de sesión. */
public interface AuthenticateUseCase {

    AuthSession login(String email, String password, String ipAddress);

    AuthSession refresh(String rawRefreshToken, String ipAddress);

    /** Idempotente: un token desconocido o ya revocado no produce error. */
    void logout(String rawRefreshToken, String ipAddress);
}
