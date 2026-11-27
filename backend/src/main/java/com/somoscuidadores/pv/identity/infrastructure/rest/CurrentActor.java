package com.somoscuidadores.pv.identity.infrastructure.rest;

import com.somoscuidadores.pv.identity.application.port.input.Actor;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** Construye el {@link Actor} a partir del JWT validado y de la petición. */
final class CurrentActor {

    private CurrentActor() {
    }

    static Actor of(Jwt jwt, HttpServletRequest request) {
        return new Actor(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("email"), request.getRemoteAddr());
    }
}
