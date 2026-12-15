package com.meetcode.recommendation.service;

import com.meetcode.recommendation.domain.Recommendations.*;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class CandidateRanker {
    private static final Comparator<Choice> ORDER = Comparator.comparingDouble(Choice::score).reversed()
            .thenComparing(Choice::problemId).thenComparing(Choice::skillId);

    public List<Choice> rank(List<Candidate> candidates, Set<UUID> unsolved, List<Skill> skills,
                             List<String> goals, Difficulty preferred, Instant now) {
        var profiles = skills.stream().collect(Collectors.toMap(Skill::skillId, Function.identity()));
        var choices = candidates.stream().filter(candidate -> unsolved.contains(candidate.problemId()))
                .flatMap(candidate -> candidate.skillIds().stream().map(id -> choice(candidate, id, profiles.get(id),
                        goals.contains(id), preferred, now)).min(ORDER).stream())
                .sorted(ORDER).toList();
        return diverse(choices, 50);
    }

    private Choice choice(Candidate candidate, String id, Skill profile, boolean goal, Difficulty preferred, Instant now) {
        Difficulty target = preferred != null ? preferred : target(profile);
        double fit = Math.max(0, 1 - 0.5 * Math.abs(target.ordinal() - candidate.difficulty().ordinal()));
        double score = 0.5 * SkillProfiles.gap(profile) + 0.3 * fit + 0.2 * SkillProfiles.recency(profile, now) + (goal ? 0.15 : 0);
        String reason = goal ? "Practice one of your selected skills."
                : profile == null || profile.masteryScore() == null ? "Build experience in a skill with limited evidence."
                : "Practice this skill at a suitable difficulty.";
        return new Choice(candidate.problemId(), candidate.problemVersion(), id, reason, score);
    }

    static Difficulty target(Skill skill) {
        if (skill == null || skill.masteryScore() == null || skill.masteryScore() < 40) return Difficulty.EASY;
        return skill.masteryScore() < 70 ? Difficulty.MEDIUM : Difficulty.HARD;
    }

    static List<Choice> diverse(List<Choice> order, int limit) {
        Map<String, Integer> used = new HashMap<>();
        List<Choice> selected = new ArrayList<>();
        List<Choice> deferred = new ArrayList<>();
        for (var candidate : order) {
            if (selected.size() == limit) break;
            if (used.getOrDefault(candidate.skillId(), 0) >= 4) deferred.add(candidate);
            else {
                selected.add(candidate);
                used.merge(candidate.skillId(), 1, Integer::sum);
            }
        }
        selected.addAll(deferred.subList(0, Math.min(deferred.size(), limit - selected.size())));
        return List.copyOf(selected);
    }
}
