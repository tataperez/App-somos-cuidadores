package com.somoscuidadores.pv.identity.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Refresh token persistido. Solo se guarda su hash (SHA-256), nunca el valor. */
public class RefreshToken {

    private final UUID id;
    private final UUID userId;
    private final String tokenHash;
    private final UUID familyId;
    private final Instant issuedAt;
    private final Instant expiresAt;
    private Instant revokedAt;
    private RevokeReason revokeReason;

    public RefreshToken(UUID id, UUID userId, String tokenHash, UUID familyId, Instant issuedAt, Instant expiresAt,
                        Instant revokedAt, RevokeReason revokeReason) {
        this.id = Objects.requireNonNull(id);
        this.userId = Objects.requireNonNull(userId);
        this.tokenHash = Objects.requireNonNull(tokenHash);
        this.familyId = Objects.requireNonNull(familyId);
        this.issuedAt = Objects.requireNonNull(issuedAt);
        this.expiresAt = Objects.requireNonNull(expiresAt);
        this.revokedAt = revokedAt;
        this.revokeReason = revokeReason;
    }

    public static RefreshToken issue(UUID userId, String tokenHash, UUID familyId, Instant now, Instant expiresAt) {
        return new RefreshToken(UUID.randomUUID(), userId, tokenHash, familyId, now, expiresAt, null, null);
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public void revoke(RevokeReason reason, Instant now) {
        if (revokedAt == null) {
            revokedAt = now;
            revokeReason = Objects.requireNonNull(reason);
        }
    }

    public UUID id() { return id; }
    public UUID userId() { return userId; }
    public String tokenHash() { return tokenHash; }
    public UUID familyId() { return familyId; }
    public Instant issuedAt() { return issuedAt; }
    public Instant expiresAt() { return expiresAt; }
    public Instant revokedAt() { return revokedAt; }
    public RevokeReason revokeReason() { return revokeReason; }
}
