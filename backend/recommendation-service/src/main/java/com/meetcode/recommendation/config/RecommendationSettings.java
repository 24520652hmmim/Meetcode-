package com.meetcode.recommendation.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.net.URI;

@Validated
@ConfigurationProperties("meetcode.recommendation")
public record RecommendationSettings(boolean enabled, boolean geminiEnabled, @NotNull URI problemUrl, String problemToken,
                                     String geminiApiKey, @NotNull @Pattern(regexp = "gemini-[a-z0-9.-]{1,70}") String model,
                                     @Min(1) @Max(30) int refreshesPerDay, @Min(0) @Max(100000) int modelCallsPerDay,
                                     @Min(0) @Max(100000000) long inputMicrosPerMillion,
                                     @Min(0) @Max(100000000) long outputMicrosPerMillion) {
    @Override public String toString() { return "RecommendationSettings[redacted]"; }
}
