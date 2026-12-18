package com.meetcode.user.config;

import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated @ConfigurationProperties("meetcode.auth")
public record AuthSettings(
        @NotBlank String privateKeyFile,
        @Min(3600) @Max(2592000) long refreshTtlSeconds,
        @Min(10) @Max(14) int bcryptCost,
        boolean cookieSecure,
        @NotEmpty List<@NotBlank String> allowedOrigins,
        @Min(10) @Max(3600) long rateWindowSeconds,
        @Min(1) @Max(1000) int rateIpLimit,
        @Min(1) @Max(100) int rateAccountLimit,
        @Min(100) @Max(100000) int rateMaxEntries) {
    @Override public String toString() { return "AuthSettings[redacted]"; }
}
