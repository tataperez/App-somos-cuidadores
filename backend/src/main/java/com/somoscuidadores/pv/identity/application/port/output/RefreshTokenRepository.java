package com.somoscuidadores.pv.identity.application.port.output;

import com.somoscuidadores.pv.identity.domain.model.RefreshToken;
import com.somoscuidadores.pv.identity.domain.model.RevokeReason;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository {

    Optional<RefreshToken> findByHashForUpdate(String tokenHash);

    void save(RefreshToken token);

    int revokeFamily(UUID familyId, RevokeReason reason, Instant now);

    int revokeAllForUser(UUID userId, RevokeReason reason, Instant now);
}
