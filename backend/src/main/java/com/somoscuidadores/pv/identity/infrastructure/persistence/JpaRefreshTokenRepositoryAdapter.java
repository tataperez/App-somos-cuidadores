package com.somoscuidadores.pv.identity.infrastructure.persistence;

import com.somoscuidadores.pv.identity.application.port.output.RefreshTokenRepository;
import com.somoscuidadores.pv.identity.domain.model.RefreshToken;
import com.somoscuidadores.pv.identity.domain.model.RevokeReason;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JpaRefreshTokenRepositoryAdapter implements RefreshTokenRepository {

    private final RefreshTokenJpaRepository jpa;

    JpaRefreshTokenRepositoryAdapter(RefreshTokenJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<RefreshToken> findByHashForUpdate(String tokenHash) {
        return jpa.lockByTokenHash(tokenHash).map(e -> new RefreshToken(e.id, e.userId, e.tokenHash, e.familyId,
            e.issuedAt, e.expiresAt, e.revokedAt, e.revokeReason));
    }

    @Override
    public void save(RefreshToken t) {
        RefreshTokenJpaEntity e = jpa.findById(t.id()).orElseGet(RefreshTokenJpaEntity::new);
        e.id = t.id();
        e.userId = t.userId();
        e.tokenHash = t.tokenHash();
        e.familyId = t.familyId();
        e.issuedAt = t.issuedAt();
        e.expiresAt = t.expiresAt();
        e.revokedAt = t.revokedAt();
        e.revokeReason = t.revokeReason();
        jpa.saveAndFlush(e);
    }

    @Override
    public int revokeFamily(UUID familyId, RevokeReason reason, Instant now) {
        return jpa.revokeFamily(familyId, reason, now);
    }

    @Override
    public int revokeAllForUser(UUID userId, RevokeReason reason, Instant now) {
        return jpa.revokeAllForUser(userId, reason, now);
    }
}
