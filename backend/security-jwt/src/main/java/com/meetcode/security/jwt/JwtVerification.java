package com.meetcode.security.jwt;

import java.time.Clock;
import java.time.Duration;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;

public final class JwtVerification {
    private JwtVerification() {}

    public static OAuth2TokenValidator<Jwt> validators(JwtSettings settings, Clock clock) {
        JwtTimestampValidator timestamp = new JwtTimestampValidator(
                Duration.ofSeconds(settings.clockSkewSeconds()));
        timestamp.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(timestamp,
                new JwtIssuerValidator(settings.issuer()), new AccessTokenValidator(settings, clock));
    }

    public static NimbusJwtDecoder decoder(JwtSettings settings, Clock clock) {
        var decoder = NimbusJwtDecoder.withPublicKey(TrustedKeys.publicKey(settings.publicKeyFile()))
                .signatureAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(validators(settings, clock));
        return decoder;
    }

    public static java.util.List<String> roles(Jwt jwt) {
        return jwt.getClaimAsStringList("roles").stream().map(role -> "ROLE_" + role).toList();
    }
}
