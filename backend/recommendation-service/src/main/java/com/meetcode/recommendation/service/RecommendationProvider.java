package com.meetcode.recommendation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.meetcode.recommendation.domain.Recommendations.Difficulty;

import java.util.List;
import java.util.UUID;

public interface RecommendationProvider {
    record Evidence(String skillId, Integer score, double confidence, long solvedCount, Difficulty targetDifficulty) {}
    record Option(UUID problemId, Difficulty difficulty, List<String> skillIds) {}
    record Input(List<Evidence> skills, List<Option> candidates, int maxItems) {}
    record Reply(JsonNode output, int inputTokens, int outputTokens) {}

    final class Unavailable extends RuntimeException {
        public Unavailable() { super("Recommendation provider unavailable"); }
    }

    Reply rank(Input input);
}
