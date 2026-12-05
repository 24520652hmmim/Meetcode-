package com.meetcode.user.security;

import com.meetcode.security.jwt.JwtSettings;
import com.meetcode.user.domain.*;
import java.time.Clock;
import java.util.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

@Component
public class JwtIssuer {
    private final JwtEncoder encoder;
    private final JwtSettings settings;
    private final Clock clock;
    public JwtIssuer(JwtEncoder encoder, JwtSettings settings, Clock clock) {
        this.encoder = encoder; this.settings = settings; this.clock = clock;
    }
    public String issue(User user) {
        var now = clock.instant();
        var claims = JwtClaimsSet.builder().issuer(settings.issuer()).subject(user.getId().toString())
                .audience(List.of(settings.audience())).issuedAt(now)
                .expiresAt(now.plusSeconds(settings.accessTtlSeconds())).id(UUID.randomUUID().toString())
                .claim("roles", user.getRoles().stream().map(Role::getName).sorted().toList()).build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(settings.keyId()).type("JWT").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
