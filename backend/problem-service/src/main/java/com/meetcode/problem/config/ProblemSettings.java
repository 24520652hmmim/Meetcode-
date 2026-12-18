package com.meetcode.problem.config;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated @ConfigurationProperties("meetcode.problem")
public record ProblemSettings(
        @Min(1) @Max(3600) int cacheTtlSeconds,
        @Min(1) @Max(10000) int cacheMaxEntries,
        @Min(1024) @Max(262144) int cacheMaxValueBytes,
        @Min(1) @Max(100) int maxTestCases,
        @Min(1024) @Max(1048576) int maxTestFileBytes,
        @Min(2048) @Max(33554432) long maxVersionBytes,
        @Min(1) @Max(1000) int maxVersions,
        boolean migrationsEnabled) {}
