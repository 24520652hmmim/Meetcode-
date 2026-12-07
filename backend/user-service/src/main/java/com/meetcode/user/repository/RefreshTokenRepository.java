package com.meetcode.user.repository;

import com.meetcode.user.domain.RefreshToken;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
    // Projection avoids loading a stale managed token before the family root lock.
    @Query("select t.familyId from RefreshToken t where t.tokenHash = :hash")
    Optional<UUID> findFamilyByHash(@Param("hash") String hash);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select t from RefreshToken t where t.id = :id")
    Optional<RefreshToken> lockFamily(@Param("id") UUID id);
    Optional<RefreshToken> findByTokenHash(String hash);
    @Modifying(flushAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now, t.revocationReason = :reason "
            + "where t.familyId = :family and t.revokedAt is null")
    int revokeFamily(@Param("family") UUID family, @Param("now") Instant now,
                     @Param("reason") String reason);
}
