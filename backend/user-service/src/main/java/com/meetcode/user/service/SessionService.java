package com.meetcode.user.service;

import com.meetcode.security.jwt.JwtSettings;
import com.meetcode.user.config.AuthSettings;
import com.meetcode.user.domain.*;
import com.meetcode.user.dto.response.TokenResponse;
import com.meetcode.user.mapper.UserMapper;
import com.meetcode.user.repository.*;
import com.meetcode.user.security.*;
import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class SessionService {
    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final AuthSettings auth;
    private final JwtSettings jwt;
    private final JwtIssuer issuer;
    private final Clock clock;
    private final EntityManager entityManager;
    private final AuthRateLimiter limiter;
    public SessionService(RefreshTokenRepository tokens, UserRepository users, AuthSettings auth,
            JwtSettings jwt, JwtIssuer issuer, Clock clock, EntityManager entityManager, AuthRateLimiter limiter) {
        this.tokens = tokens; this.users = users; this.auth = auth;
        this.jwt = jwt; this.issuer = issuer; this.clock = clock; this.entityManager = entityManager; this.limiter = limiter;
    }
    @Transactional(propagation = Propagation.MANDATORY)
    public AuthSession start(User user) {
        Instant now = clock.instant();
        Instant deadline = now.plusSeconds(auth.refreshTtlSeconds());
        UUID root = UUID.randomUUID();
        String raw = RefreshSecrets.generate();
        tokens.saveAndFlush(RefreshToken.create(root, user.getId(), RefreshSecrets.digest(raw), root, now, deadline));
        return response(user, raw, deadline);
    }
    private AuthSession response(User user, String raw, Instant deadline) {
        return new AuthSession(new TokenResponse(issuer.issue(user), "Bearer", jwt.accessTtlSeconds(),
                UserMapper.loginUser(user)), raw, deadline);
    }
    private Optional<RefreshToken> lockBySecret(String raw) {
        if (!RefreshSecrets.wellFormed(raw)) return Optional.empty();
        String hash = RefreshSecrets.digest(raw);
        Optional<UUID> family = tokens.findFamilyByHash(hash);
        if (family.isEmpty()) return Optional.empty();
        // PostgreSQL enforces the bound even if the JPA provider ignores lock hints.
        entityManager.createNativeQuery("SET LOCAL lock_timeout = '3s'").executeUpdate();
        if (tokens.lockFamily(family.get()).isEmpty()) return Optional.empty();
        return tokens.findByTokenHash(hash);
    }
    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = 10)
    public RefreshResult rotate(String raw) {
        Optional<RefreshToken> found = lockBySecret(raw);
        if (found.isEmpty()) return RefreshResult.rejected();
        RefreshToken previous = found.get();
        Instant now = clock.instant();
        if (!previous.getFamilyExpiresAt().isAfter(now)) return RefreshResult.rejected();
        if (previous.getRevokedAt() != null) {
            // Return a failure value, not an exception: this revocation must COMMIT before HTTP 401.
            tokens.revokeFamily(previous.getFamilyId(), now, "REUSE_DETECTED");
            return RefreshResult.rejected();
        }
        if (!previous.getExpiresAt().isAfter(now)) return RefreshResult.rejected();
        Optional<User> owner = users.findWithRoles(previous.getUserId());
        if (owner.isEmpty() || owner.get().getStatus() != UserStatus.ACTIVE) {
            tokens.revokeFamily(previous.getFamilyId(), now, "ACCOUNT_DISABLED");
            return RefreshResult.rejected();
        }
        limiter.account("refresh", previous.getUserId().toString());
        String replacement = RefreshSecrets.generate();
        UUID id = UUID.randomUUID();
        // Persist successor before linking the FK from its predecessor.
        tokens.saveAndFlush(RefreshToken.create(id, previous.getUserId(), RefreshSecrets.digest(replacement),
                previous.getFamilyId(), now, previous.getFamilyExpiresAt()));
        previous.rotate(id, now);
        tokens.flush();
        return new RefreshResult(response(owner.get(), replacement, previous.getFamilyExpiresAt()));
    }
    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = 10)
    public void logout(String raw) {
        lockBySecret(raw).ifPresent(token ->
                tokens.revokeFamily(token.getFamilyId(), clock.instant(), "LOGOUT"));
    }
}
