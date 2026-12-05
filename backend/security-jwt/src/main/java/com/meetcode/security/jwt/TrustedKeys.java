package com.meetcode.security.jwt;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.interfaces.RSAPublicKey;
import org.springframework.security.converter.RsaKeyConverters;

public final class TrustedKeys {
    private TrustedKeys() {}

    public static RSAPublicKey publicKey(String file) {
        try (InputStream input = Files.newInputStream(Path.of(file))) {
            RSAPublicKey key = RsaKeyConverters.x509().convert(input);
            if (key == null || key.getModulus().bitLength() < 2048) {
                throw new IllegalArgumentException();
            }
            return key;
        } catch (Exception ignored) {
            throw new IllegalStateException("JWT public key must be a valid RSA key of at least 2048 bits");
        }
    }
}
