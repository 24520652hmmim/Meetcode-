package com.meetcode.user.config;

import com.meetcode.security.jwt.*;
import com.meetcode.security.mvc.SecurityResponses;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.nio.file.*;
import java.security.interfaces.*;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.*;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AuthSettings.class, JwtSettings.class})
public class AuthCryptographyConfiguration {
    @Bean Clock authClock() { return Clock.systemUTC(); }
    @Bean PasswordEncoder passwordEncoder(AuthSettings settings) {
        return new BCryptPasswordEncoder(settings.bcryptCost());
    }
    @Bean JwtDecoder jwtDecoder(JwtSettings settings, Clock clock) {
        return JwtVerification.decoder(settings, clock);
    }
    @Bean SecurityResponses securityResponses(ObjectMapper mapper) { return new SecurityResponses(mapper); }
    @Bean JwtEncoder jwtEncoder(AuthSettings auth, JwtSettings jwt, Environment environment) {
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        if (!local && !auth.cookieSecure()) {
            throw new IllegalStateException("Secure refresh cookies are mandatory outside local/test");
        }
        if (auth.allowedOrigins().stream().anyMatch(origin -> origin.contains("*")
                || !(origin.startsWith("https://") || local && origin.startsWith("http://")))) {
            throw new IllegalStateException("Auth origins must be exact trusted origins with HTTPS outside local/test");
        }
        RSAPublicKey publicKey = TrustedKeys.publicKey(jwt.publicKeyFile());
        try (var input = Files.newInputStream(Path.of(auth.privateKeyFile()))) {
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(input);
            if (privateKey == null || privateKey.getModulus().bitLength() < 2048
                    || !privateKey.getModulus().equals(publicKey.getModulus())) {
                throw new IllegalArgumentException();
            }
            var key = new RSAKey.Builder(publicKey).privateKey(privateKey).keyID(jwt.keyId()).build();
            return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        } catch (Exception ignored) {
            throw new IllegalStateException("JWT private key must be a valid PKCS8 RSA key matching the trusted public key");
        }
    }
}
