package com.meetcode.security.jwt;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.assertj.core.api.Assertions.assertThat;

class AccessTokenValidatorTest {
    private static final Instant NOW = Instant.parse("2026-12-05T00:00:00Z");
    private final JwtSettings settings = new JwtSettings("https://issuer.test", "meetcode-api", "unused", "test-key", 900, 30);
    private Jwt.Builder token() {
        return Jwt.withTokenValue("synthetic-token").header("alg", "RS256").header("kid", "test-key")
                .issuer(settings.issuer()).subject(UUID.randomUUID().toString()).claim("jti", UUID.randomUUID().toString())
                .audience(List.of(settings.audience())).issuedAt(NOW).expiresAt(NOW.plusSeconds(900))
                .claim("roles", List.of("USER"));
    }
    @Test void acceptsRequiredClaims() {
        assertThat(JwtVerification.validators(settings, Clock.fixed(NOW, ZoneOffset.UTC)).validate(token().build()).hasErrors()).isFalse();
    }
    @Test void rejectsWrongAudienceIssuerAlgorithmSubjectAndRoleShapes() {
        var validator = JwtVerification.validators(settings, Clock.fixed(NOW, ZoneOffset.UTC));
        List<Jwt> bad = List.of(token().audience(List.of("other")).build(), token().issuer("https://wrong.test").build(),
                token().header("alg", "HS256").build(), token().subject("not-a-uuid").build(),
                token().claim("roles", List.of("SUPERUSER")).build(), token().claim("roles", "ADMIN").build(),
                token().claim("roles", List.of("USER", "USER")).build(), token().header("kid", "wrong").build(),
                token().expiresAt(NOW.minusSeconds(31)).issuedAt(NOW.minusSeconds(900)).build(),
                token().claims(claims -> claims.remove("sub")).build(),
                token().notBefore(NOW.plusSeconds(31)).build());
        for (Jwt jwt : bad) assertThat(validator.validate(jwt).hasErrors()).isTrue();
    }
}
