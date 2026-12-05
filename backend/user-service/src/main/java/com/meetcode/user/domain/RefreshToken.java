package com.meetcode.user.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "refresh_tokens", schema = "app")
public class RefreshToken {
    @Id private UUID id;
    @Column(name = "user_id", nullable = false, updatable = false) private UUID userId;
    @Column(name = "token_hash", nullable = false, unique = true, length = 64, columnDefinition = "char(64)", updatable = false)
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR)
    private String tokenHash;
    @Column(name = "family_id", nullable = false, updatable = false) private UUID familyId;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "expires_at", nullable = false, updatable = false) private Instant expiresAt;
    @Column(name = "family_expires_at", nullable = false, updatable = false) private Instant familyExpiresAt;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Column(name = "replaced_by") private UUID replacedBy;
    @Column(name = "revocation_reason", length = 32) private String revocationReason;

    protected RefreshToken() {}
    public static RefreshToken create(UUID id, UUID userId, String hash, UUID familyId,
                                      Instant now, Instant deadline) {
        RefreshToken token = new RefreshToken();
        token.id = id; token.userId = userId; token.tokenHash = hash; token.familyId = familyId;
        token.createdAt = now; token.expiresAt = deadline; token.familyExpiresAt = deadline;
        return token;
    }
    public void rotate(UUID replacement, Instant now) {
        revokedAt = now; replacedBy = replacement; revocationReason = "ROTATED";
    }
    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public UUID getFamilyId() { return familyId; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getFamilyExpiresAt() { return familyExpiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public UUID getReplacedBy() { return replacedBy; }
}
