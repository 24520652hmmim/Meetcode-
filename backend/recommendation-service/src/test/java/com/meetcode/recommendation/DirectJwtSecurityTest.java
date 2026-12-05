package com.meetcode.recommendation;

import com.meetcode.recommendation.controller.DiagnosticController;
import com.meetcode.recommendation.config.RequestIdFilter;
import com.meetcode.security.mvc.ResourceServerConfiguration;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(DiagnosticController.class)
@Import({ResourceServerConfiguration.class, RequestIdFilter.class})
@ActiveProfiles("test")
class DirectJwtSecurityTest {
    private static final KeyPair PAIR;
    private static final Path PUBLIC;
    static {
        try {
            var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048); PAIR = generator.generateKeyPair();
            PUBLIC = Files.createTempFile("meetcode-recommendation-public-", ".pem");
            Files.writeString(PUBLIC, "-----BEGIN PUBLIC KEY-----\n"
                    + Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(PAIR.getPublic().getEncoded())
                    + "\n-----END PUBLIC KEY-----\n");
        } catch (Exception failure) { throw new ExceptionInInitializerError("Cannot create test public key"); }
    }
    @DynamicPropertySource static void settings(DynamicPropertyRegistry registry) {
        registry.add("meetcode.jwt.public-key-file", PUBLIC::toString);
        registry.add("meetcode.jwt.issuer", () -> "https://issuer.test");
        registry.add("meetcode.jwt.audience", () -> "meetcode-api");
        registry.add("meetcode.jwt.key-id", () -> "test-key");
    }
    @Autowired MockMvc mvc;
    private String token(String audience) {
        var key = new RSAKey.Builder((RSAPublicKey) PAIR.getPublic()).privateKey((RSAPrivateKey) PAIR.getPrivate()).keyID("test-key").build();
        var encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("https://issuer.test").audience(List.of(audience))
                .subject(UUID.randomUUID().toString()).id(UUID.randomUUID().toString()).issuedAt(now)
                .expiresAt(now.plusSeconds(600)).claim("roles", List.of("USER")).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).keyId("test-key").build(), claims)).getTokenValue();
    }
    @Test void validatesBearerEvenWhenBypassingGateway() throws Exception {
        mvc.perform(get("/api/v1/system/recommendation/ping").header("Authorization", "Bearer " + token("meetcode-api")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.service").value("recommendation-service"));
        mvc.perform(get("/api/v1/system/recommendation/ping").header("Authorization", "Bearer " + token("wrong")))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/internal/not-implemented").header("Authorization", "Bearer " + token("meetcode-api")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/internal/not-implemented")).andExpect(status().isUnauthorized());
    }
    @AfterAll static void cleanup() throws Exception { Files.deleteIfExists(PUBLIC); }
}
