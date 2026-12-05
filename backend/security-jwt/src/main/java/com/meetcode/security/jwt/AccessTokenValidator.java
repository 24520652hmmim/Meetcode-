package com.meetcode.security.jwt;

import java.time.Clock;
import java.util.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.Jwt;

public final class AccessTokenValidator implements OAuth2TokenValidator<Jwt> {
    private final JwtSettings settings;
    private final Clock clock;

    public AccessTokenValidator(JwtSettings settings, Clock clock) {
        this.settings = settings;
        this.clock = clock;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        try {
            Object claim = jwt.getClaims().get("roles");
            boolean validRoles = claim instanceof List<?> roles && !roles.isEmpty()
                    && roles.size() <= 2 && new HashSet<>(roles).size() == roles.size()
                    && roles.stream().allMatch(role -> role instanceof String
                        && Set.of("USER", "ADMIN").contains(role));
            UUID subject = UUID.fromString(jwt.getSubject());
            UUID id = UUID.fromString(jwt.getId());
            boolean valid = subject.toString().equals(jwt.getSubject())
                    && id.toString().equals(jwt.getId()) && validRoles
                    && "RS256".equals(jwt.getHeaders().get("alg"))
                    && settings.keyId().equals(jwt.getHeaders().get("kid"))
                    && jwt.getAudience().contains(settings.audience())
                    && jwt.getIssuedAt() != null && jwt.getExpiresAt() != null
                    && jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
                    && !jwt.getIssuedAt().isAfter(clock.instant().plusSeconds(settings.clockSkewSeconds()))
                    && !jwt.getExpiresAt().isAfter(jwt.getIssuedAt().plusSeconds(settings.accessTtlSeconds()));
            if (valid) return OAuth2TokenValidatorResult.success();
        } catch (RuntimeException ignored) {
            // All invalid claim shapes use the same safe error.
        }
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Invalid access token", null));
    }
}
