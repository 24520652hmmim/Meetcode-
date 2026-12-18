package com.meetcode.submission.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("meetcode.submission.queue")
public record QueueReliabilitySettings(
        @Min(1) @Max(100_000) int maxOutstanding,
        @Min(60) @Max(604800) int maxWaitingAgeSeconds,
        boolean automaticRecovery,
        boolean operatorReplay,
        @Min(900) @Max(604800) int staleSeconds,
        @Min(1) @Max(3) int maxReplays) {}
