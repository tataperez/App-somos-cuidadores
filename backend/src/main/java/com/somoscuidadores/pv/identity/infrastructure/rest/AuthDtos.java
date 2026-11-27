package com.somoscuidadores.pv.identity.infrastructure.rest;

import com.somoscuidadores.pv.identity.application.port.input.AuthSession;
import com.somoscuidadores.pv.identity.application.port.input.UserView;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

final class AuthDtos {

    private AuthDtos() {
    }

    record LoginRequest(
            @NotBlank(message = "Escribe tu correo electrónico") @Size(max = 254) String email,
            @NotBlank(message = "Escribe tu contraseña") @Size(max = 256) String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=" + email + ", password=***]";
        }
    }

    record ChangePasswordRequest(
            @NotBlank(message = "Escribe tu contraseña actual") @Size(max = 256) String currentPassword,
            @NotBlank(message = "Escribe la nueva contraseña") @Size(max = 256) String newPassword) {

        @Override
        public String toString() {
            return "ChangePasswordRequest[***]";
        }
    }

    /** El refresh token NO va en el cuerpo: viaja solo en la cookie HttpOnly. */
    record TokenResponse(String accessToken, String tokenType, Instant expiresAt, UserView user) {

        static TokenResponse from(AuthSession s) {
            return new TokenResponse(s.accessToken(), "Bearer", s.accessTokenExpiresAt(), s.user());
        }
    }
}
