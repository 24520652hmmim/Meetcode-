package com.meetcode.recommendation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.meetcode.recommendation.domain.Recommendations.Choice;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

final class RankingOutput {
    static final Map<String, String> REASONS = Map.of(
            "TARGET_SKILL", "Practice one of the skills selected for this session.",
            "DIFFICULTY_FIT", "Practice a relevant skill at a suitable difficulty.",
            "VARIETY", "Add variety to the skills practiced in this session.",
            "BUILD_EVIDENCE", "Build experience in a skill with limited practice evidence.");

    private RankingOutput() {}

    static List<Choice> validate(JsonNode root, List<Choice> baseline, RecommendationProvider.Input input) {
        if (root == null || !root.isObject() || root.size() != 1 || !root.path("items").isArray()
                || root.path("items").isEmpty() || root.path("items").size() > input.maxItems()) return List.of();
        var options = new HashMap<String, RecommendationProvider.Option>();
        var original = new HashMap<String, Choice>();
        input.candidates().forEach(candidate -> options.put(candidate.problemId().toString(), candidate));
        baseline.forEach(choice -> original.put(choice.problemId().toString(), choice));
        var seen = new HashSet<String>();
        var chosen = new ArrayList<Choice>();
        for (var item : root.path("items")) {
            if (!item.isObject() || item.size() != 3 || !item.path("problemId").isTextual()
                    || !item.path("skillId").isTextual() || !item.path("reason").isTextual()) return List.of();
            String id = item.path("problemId").asText();
            String skill = item.path("skillId").asText();
            String reason = REASONS.get(item.path("reason").asText());
            var option = options.get(id);
            var choice = original.get(id);
            if (option == null || choice == null || !option.skillIds().contains(skill) || reason == null || !seen.add(id))
                return List.of();
            chosen.add(new Choice(choice.problemId(), choice.problemVersion(), skill, reason, choice.score()));
        }
        for (var choice : baseline) if (!seen.contains(choice.problemId().toString())) chosen.add(choice);
        return CandidateRanker.diverse(chosen, input.maxItems());
    }
}
