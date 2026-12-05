package com.meetcode.common;

import java.util.UUID;
import java.util.regex.Pattern;

public final class CorrelationIds {
    public static final String HEADER = "X-Request-ID";
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private CorrelationIds() {}

    public static UUID resolve(String value) {
        return value != null && UUID_PATTERN.matcher(value).matches()
                ? UUID.fromString(value)
                : UUID.randomUUID();
    }
}
