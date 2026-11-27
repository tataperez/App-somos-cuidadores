package com.somoscuidadores.pv.identity.infrastructure.rest;

import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Cookie del refresh token: HttpOnly (inaccesible para JavaScript, frente a XSS), SameSite=Strict
 * (frente a CSRF) y limitada a la ruta de autenticación. {@code Secure} se exige salvo en desarrollo local.
 */
@Component
class RefreshCookie {

    static final String NAME = "pv_refresh";
    static final String PATH = "/api/v1/auth";

    private final boolean secure;

    RefreshCookie(@Value("${app.auth.refresh-cookie-secure:true}") boolean secure) {
        this.secure = secure;
    }

    String issue(String rawToken, Instant expiresAt, Instant now) {
        return base(rawToken).maxAge(Duration.between(now, expiresAt)).build().toString();
    }

    String clear() {
        return base("").maxAge(0).build().toString();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(secure).sameSite("Strict").path(PATH);
    }
}
