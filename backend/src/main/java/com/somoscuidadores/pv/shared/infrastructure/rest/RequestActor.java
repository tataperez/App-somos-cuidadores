package com.somoscuidadores.pv.shared.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.model.Actor;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/** Construye el {@link Actor} (quién hace la operación) a partir del JWT validado y de la petición. */
public final class RequestActor {

    private RequestActor() {
    }

    public static Actor of(Jwt jwt, HttpServletRequest request) {
        return new Actor(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("email"), request.getRemoteAddr());
    }
}
