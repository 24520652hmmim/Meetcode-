package com.meetcode.submission.config;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated @ConfigurationProperties("meetcode.submission")
public record SubmissionSettings(
        @NotBlank String problemBaseUrl,String problemServiceToken,String evaluationTokenHash,
        @Min(100) @Max(5000) int problemConnectTimeoutMs,@Min(100) @Max(10000) int problemReadTimeoutMs,
        @Min(1) @Max(65536) int maxSourceBytes,@Min(65536) @Max(524288) int maxRequestBytes,
        @Min(1) @Max(100) int rateLimit,@Min(1) @Max(3600) int rateWindowSeconds,
        @Min(24) int idempotencyRetentionHours,@Min(1) @Max(100) int outboxBatchSize,
        @Min(100) @Max(60000) int outboxPollMs,@Min(10) @Max(300) int outboxLeaseSeconds,
        @Min(500) @Max(10000) int confirmTimeoutMs,@Min(1) @Max(100) int outboxMaxAttempts,
        @Min(1) long outboxMaxBacklog,@Min(1) long outboxMaxAgeSeconds,
        @Min(1024) @Max(262144) int maxEventBytes,boolean relayEnabled) {
    @AssertTrue(message="Outbox lease must exceed confirm timeout plus a five-second margin")
    public boolean isLeaseBounded() { return outboxLeaseSeconds*1000L>confirmTimeoutMs+5000L; }
    @AssertTrue(message="Evaluation credential must be empty or a SHA-256 hex digest")
    public boolean isEvaluationHashValid() { return evaluationTokenHash==null || evaluationTokenHash.isEmpty() || evaluationTokenHash.matches("[a-f0-9]{64}"); }
    @Override public String toString() { return "SubmissionSettings[redacted]"; }
}
