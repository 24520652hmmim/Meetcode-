package com.meetcode.battle.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.net.URI;

@Validated
@ConfigurationProperties("meetcode.battle")
public record BattleSettings(boolean enabled, URI userUrl, URI problemUrl, URI submissionUrl,
                             String submissionToken, String submissionTokenHash,
                             @Min(30) @Max(3600) int roomSeconds,
                             @Min(30) @Max(3600) int durationSeconds,
                             @Min(60) @Max(7200) int settlementSeconds,
                             @Min(10) @Max(2000) int initialRange,
                             @Min(1) @Max(1000) int rangeStep,
                             @Min(1) @Max(300) int expandEverySeconds,
                             @Min(10) @Max(10000) int maxRange,
                             @Min(30) @Max(3600) int maxWaitSeconds) {
    @Override public String toString() { return "BattleSettings[redacted]"; }

    public void requireEnabled() {
        if (!enabled) throw new com.meetcode.battle.exception.ApiException(404, "BATTLE_DISABLED", "Battle is disabled");
    }
}
