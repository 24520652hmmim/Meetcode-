package com.meetcode.problem.security;

import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated @ConfigurationProperties("meetcode.internal")
public record InternalSettings(
        @Pattern(regexp="|[a-f0-9]{64}") String submissionTokenHash,
        @Pattern(regexp="|[a-f0-9]{64}") String evaluationTokenHash,
        @Pattern(regexp="|[a-f0-9]{64}") String recommendationTokenHash) {
    @Override public String toString() { return "InternalSettings[redacted]"; }
}
