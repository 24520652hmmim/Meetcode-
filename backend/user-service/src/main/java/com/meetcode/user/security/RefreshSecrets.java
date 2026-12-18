package com.meetcode.user.security;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

public final class RefreshSecrets {
    private static final SecureRandom RANDOM = new SecureRandom();
    private RefreshSecrets() {}
    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    public static boolean wellFormed(String token) {
        return token != null && token.matches("[A-Za-z0-9_-]{43}");
    }
    public static String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Required SHA-256 provider is unavailable");
        }
    }
}
