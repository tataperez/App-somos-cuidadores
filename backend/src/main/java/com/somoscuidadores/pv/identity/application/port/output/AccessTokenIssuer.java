package com.somoscuidadores.pv.identity.application.port.output;

import com.somoscuidadores.pv.identity.domain.model.User;
import java.time.Instant;

public interface AccessTokenIssuer {

    AccessToken issue(User user, Instant now);

    record AccessToken(String value, Instant expiresAt) {
    }
}
