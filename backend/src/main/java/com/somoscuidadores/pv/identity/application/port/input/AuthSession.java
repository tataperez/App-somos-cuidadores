package com.somoscuidadores.pv.identity.application.port.input;

import java.time.Instant;

/** Resultado de un inicio de sesión o renovación. {@code refreshToken} es el valor en claro: solo viaja en una cookie HttpOnly. */
public record AuthSession(
        String accessToken,
        Instant accessTokenExpiresAt,
        String refreshToken,
        Instant refreshTokenExpiresAt,
        UserView user) {

    @Override
    public String toString() {
        return "AuthSession[user=" + user.email() + ", tokens=***]";
    }
}
