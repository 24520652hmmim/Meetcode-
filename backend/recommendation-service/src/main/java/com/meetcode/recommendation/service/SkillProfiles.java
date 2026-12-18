package com.meetcode.recommendation.service;

import com.meetcode.recommendation.domain.Recommendations.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SkillProfiles {
    private final SkillEvidence evidence;

    public SkillProfiles(SkillEvidence evidence) { this.evidence = evidence; }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public SkillProfile get(UUID user, List<Tag> tags) {
        long version = evidence.version(user);
        Map<String, Counts> counts = evidence.counts(user).stream().collect(Collectors.toMap(Counts::skillId, Function.identity()));
        var groups = Arrays.stream(Tier.values()).map(tier -> new Group(tier, tags.stream().filter(tag -> tag.tier() == tier)
                .map(tag -> score(tag, counts.get(tag.id())))
                .sorted(Comparator.comparing(Skill::label).thenComparing(Skill::skillId)).toList())).toList();
        return new SkillProfile(version, 1, groups);
    }

    static Skill score(Tag tag, Counts counts) {
        if (counts == null || counts.attempted() == 0)
            return new Skill(tag.id(), tag.label(), 0, 0, 0, 0, 0, 0, 0, null, 0, "UNKNOWN", null);
        double confidence = Math.min(1, counts.attempted() / 10.0);
        double success = (double) counts.solved() / counts.attempted();
        double depth = Math.min(1, (counts.easy() + 2.0 * counts.medium() + 3.0 * counts.hard()) / 20);
        int score = (int) Math.round(100 * (0.5 * success + 0.5 * depth) * confidence);
        String state = score < 40 ? "DEVELOPING" : score < 70 ? "PRACTICING" : "STRONG";
        return new Skill(tag.id(), tag.label(), counts.solved(), counts.attempted(), counts.easy(), counts.medium(), counts.hard(),
                counts.attempts(), counts.accepted(), score, confidence, state, counts.lastActivity());
    }

    static double recency(Skill skill, Instant now) {
        return skill == null || skill.lastActivityAt() == null ? 0.5
                : Math.clamp(Duration.between(skill.lastActivityAt(), now).toDays() / 30.0, 0, 1);
    }

    static double gap(Skill skill) {
        return skill == null || skill.masteryScore() == null ? 0.5
                : (1 - skill.masteryScore() / 100.0) * (0.5 + 0.5 * skill.confidence());
    }

    static List<Skill> gaps(SkillProfile profile, Instant now) {
        return profile.groups().stream().flatMap(group -> group.skills().stream())
                .sorted(Comparator.<Skill>comparingInt(skill -> skill.masteryScore() == null ? 1 : 0)
                        .thenComparing(Comparator.comparingDouble((Skill skill) -> .75 * gap(skill) + .25 * recency(skill, now)).reversed())
                        .thenComparing(Skill::skillId)).toList();
    }
}
