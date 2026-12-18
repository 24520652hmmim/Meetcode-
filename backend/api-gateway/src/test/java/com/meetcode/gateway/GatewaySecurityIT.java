package com.meetcode.gateway;

import com.meetcode.gateway.config.UserRoutePolicy;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.*;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient @ActiveProfiles("test")
class GatewaySecurityIT {
    private static final AtomicInteger HITS = new AtomicInteger();
    private static final KeyPair PAIR;
    private static final Path PUBLIC;
    private static final DisposableServer UPSTREAM;
    static {
        try {
            var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048); PAIR = generator.generateKeyPair();
            PUBLIC = Files.createTempFile("meetcode-gateway-public-", ".pem");
            Files.writeString(PUBLIC, "-----BEGIN PUBLIC KEY-----\n"
                    + Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(PAIR.getPublic().getEncoded())
                    + "\n-----END PUBLIC KEY-----\n");
            UPSTREAM = HttpServer.create().host("127.0.0.1").port(0).handle((request,response) -> {
                HITS.incrementAndGet();
                response.addHeader("Content-Type", "application/json");
                response.addHeader("Set-Cookie", "synthetic=fixture; HttpOnly; Path=/api/v1/auth; SameSite=Lax");
                response.addHeader("X-Request-ID", request.requestHeaders().get("X-Request-ID"));
                return response.sendString(Mono.just("{\"success\":true}"));
            }).bindNow();
        } catch (Exception failure) { throw new ExceptionInInitializerError("Cannot initialize gateway fixtures"); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("meetcode.jwt.issuer", () -> "https://issuer.test");
        registry.add("meetcode.jwt.audience", () -> "meetcode-api");
        registry.add("meetcode.jwt.key-id", () -> "test-key");
        registry.add("meetcode.jwt.public-key-file", PUBLIC::toString);
        registry.add("AUTH_ALLOWED_ORIGINS", () -> "http://localhost:5173");
        registry.add("AUTH_USER_ROUTES_ENABLED", () -> "true");
        registry.add("USER_SERVICE_URL", () -> "http://127.0.0.1:" + UPSTREAM.port());
        registry.add("PROBLEM_ROUTES_ENABLED", () -> "true");
        registry.add("PROBLEM_SERVICE_URL", () -> "http://127.0.0.1:" + UPSTREAM.port());
    }
    @Autowired WebTestClient client;
    private String jwt(KeyPair pair, String audience, String issuer, Instant expiration) {
        var rsa = new RSAKey.Builder((RSAPublicKey) pair.getPublic()).privateKey((RSAPrivateKey) pair.getPrivate()).keyID("test-key").build();
        var encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsa)));
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(issuer).subject(UUID.randomUUID().toString())
                .audience(List.of(audience)).id(UUID.randomUUID().toString()).issuedAt(expiration.isBefore(now) ? expiration.minusSeconds(900) : now)
                .expiresAt(expiration).claim("roles", List.of("USER")).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).keyId("test-key").build(),claims)).getTokenValue();
    }
    private String valid() { return jwt(PAIR, "meetcode-api", "https://issuer.test", Instant.now().plusSeconds(600)); }
    @Test void privateRoutesRequireValidatedBearerAndPreserveCorrelation() {
        client.get().uri("/api/v1/users/me").exchange().expectStatus().isUnauthorized();
        String id = UUID.randomUUID().toString();
        client.get().uri("/api/v1/users/me").header("Authorization", "Bearer " + valid()).header("X-Request-ID", id)
                .exchange().expectStatus().isOk().expectHeader().valueEquals("X-Request-ID", id);
    }
    @Test void rejectsSignatureIssuerAudienceAndExpiry() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
        for (String token : List.of(jwt(generator.generateKeyPair(), "meetcode-api", "https://issuer.test", Instant.now().plusSeconds(600)),
                jwt(PAIR, "wrong", "https://issuer.test", Instant.now().plusSeconds(600)),
                jwt(PAIR, "meetcode-api", "https://wrong.test", Instant.now().plusSeconds(600)),
                jwt(PAIR, "meetcode-api", "https://issuer.test", Instant.now().minusSeconds(60)))) {
            client.get().uri("/api/v1/users/me").header("Authorization", "Bearer " + token).exchange().expectStatus().isUnauthorized();
        }
    }
    @Test void futureOwnersAndInternalPathsNeverReachUser() {
        int before = HITS.get();
        for (String path : List.of("/api/v1/users/me/submissions", "/api/v1/users/me/battles", "/api/v1/users/me/skills",
                "/api/v1/users/me/recommendations", "/api/v1/users/me/recommendations/one", "/internal/users", "/v3/api-docs")) {
            client.get().uri(path).header("Authorization", "Bearer " + valid()).exchange().expectStatus().isForbidden();
        }
        assertThat(HITS.get()).isEqualTo(before);
    }
    @Test void cookieMutationRequiresOriginAndPreservesCookieWithoutBearer() {
        client.post().uri("/api/v1/auth/refresh").exchange().expectStatus().isForbidden();
        client.post().uri("/api/v1/auth/refresh").header("Origin", "https://untrusted.test").exchange().expectStatus().isForbidden();
        client.post().uri("/api/v1/auth/refresh").header("Origin", "http://localhost:5173")
                .header("Authorization", "Bearer expired-or-invalid").exchange().expectStatus().isOk()
                .expectHeader().exists("Set-Cookie");
        client.options().uri("/api/v1/auth/login").header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST").header("Access-Control-Request-Headers", "Content-Type")
                .exchange().expectStatus().isOk().expectHeader().valueEquals("Access-Control-Allow-Credentials", "true");
    }

    @Test void bearerRoutesDoNotAllowCredentialedCorsAndInternalRatingIsNeverProxied() {
        client.options().uri("/api/v1/users/me").header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "GET").header("Access-Control-Request-Headers", "Authorization")
                .exchange().expectStatus().isOk().expectHeader().doesNotExist("Access-Control-Allow-Credentials");
        int before = HITS.get();
        client.get().uri("/internal/v1/users/" + UUID.randomUUID() + "/rating")
                .header("Authorization", "Bearer " + valid()).exchange().expectStatus().isForbidden();
        assertThat(HITS.get()).isEqualTo(before);
    }

    @Test void regularUserCannotReachProblemAdministration() {
        int before = HITS.get();
        client.get().uri("/api/v1/admin/problems").header("Authorization", "Bearer " + valid())
                .exchange().expectStatus().isForbidden();
        assertThat(HITS.get()).isEqualTo(before);
    }
    @AfterAll static void cleanup() throws Exception { UPSTREAM.disposeNow(); Files.deleteIfExists(PUBLIC); }
}
