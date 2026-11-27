package com.somoscuidadores.pv.identity.infrastructure.security;

import com.somoscuidadores.pv.identity.application.port.output.AccessTokenIssuer;
import com.somoscuidadores.pv.identity.domain.model.User;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** Access token de vida corta. Lleva solo lo necesario para autorizar: id, correo, nombre y rol. */
@Component
class JwtAccessTokenIssuer implements AccessTokenIssuer {

    static final String CLAIM_ROLE = "role";
    static final String CLAIM_EMAIL = "email";
    static final String CLAIM_NAME = "name";

    private final JwtEncoder encoder;
    private final Duration ttl;

    JwtAccessTokenIssuer(JwtEncoder encoder, @Value("${app.auth.access-token-ttl:PT15M}") Duration ttl) {
        this.encoder = encoder;
        this.ttl = ttl;
    }

    @Override
    public AccessToken issue(User user, Instant now) {
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer(JwtConfig.ISSUER)
            .subject(user.id().toString())
            .issuedAt(now)
            .expiresAt(expiresAt)
            .claim(CLAIM_EMAIL, user.email().value())
            .claim(CLAIM_NAME, user.fullName())
            .claim(CLAIM_ROLE, user.role().name())
            .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(value, expiresAt);
    }
}
