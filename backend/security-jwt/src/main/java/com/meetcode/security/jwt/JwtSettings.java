package com.meetcode.security.jwt;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("meetcode.jwt")
public record JwtSettings(
        @NotBlank String issuer,
        @NotBlank String audience,
        @NotBlank String publicKeyFile,
        @NotBlank String keyId,
        @Min(60) @Max(900) long accessTtlSeconds,
        @Min(0) @Max(60) long clockSkewSeconds) {}
