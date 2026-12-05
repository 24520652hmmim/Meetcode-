package com.meetcode.user.repository;

import com.meetcode.user.domain.RefreshToken;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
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
