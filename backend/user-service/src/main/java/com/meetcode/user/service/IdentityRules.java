package com.meetcode.user.service;

import com.meetcode.user.exception.ApiException;
import java.util.Locale;

public final class IdentityRules {
    private IdentityRules() {}
    public static String identifier(String value) { return value.strip().toLowerCase(Locale.ROOT); }
    public static String username(String value) {
        String canonical = identifier(value);
        if (!canonical.matches("[a-z0-9_]{3,32}")) {
            throw new ApiException(400, "VALIDATION_ERROR", "Invalid username");
        }
        return canonical;
    }
    public static String displayName(String value) {
        String canonical = value.strip();
        int length = canonical.codePointCount(0, canonical.length());
        if (length < 1 || length > 80) {
            throw new ApiException(400, "VALIDATION_ERROR", "Display name must contain 1 to 80 characters");
        }
        return canonical;
    }
}
