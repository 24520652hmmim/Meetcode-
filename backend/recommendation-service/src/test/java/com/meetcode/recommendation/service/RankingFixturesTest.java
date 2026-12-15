package com.meetcode.recommendation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.recommendation.domain.Recommendations.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RankingFixturesTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static final Tag ARRAYS = new Tag("array", "Arrays", Tier.FUNDAMENTAL, true);
    private static final Tag HASH = new Tag("hash-table", "Hash tables", Tier.INTERMEDIATE, true);
    private final ObjectMapper json = new ObjectMapper();

    @Test void masteryUsesDistinctSolvesAndEvidenceConfidence() {
        var unknown = SkillProfiles.score(ARRAYS, null);
        assertThat(unknown.masteryScore()).isNull();
        assertThat(unknown.state()).isEqualTo("UNKNOWN");
        var first = SkillProfiles.score(ARRAYS, new Counts("array", 1, 1, 1, 0, 0, 1, 1, NOW));
        var repeated = SkillProfiles.score(ARRAYS, new Counts("array", 1, 1, 1, 0, 0, 20, 20, NOW));
        assertThat(repeated.masteryScore()).isEqualTo(first.masteryScore()).isEqualTo(5);
        assertThat(repeated.confidence()).isEqualTo(0.1);
        assertThat(repeated.attempts()).isEqualTo(20);
        var example = SkillProfiles.score(ARRAYS, new Counts("array", 10, 5, 3, 2, 0, 17, 5, NOW));
        assertThat(example.masteryScore()).isEqualTo(43);
    }

    @Test void syntheticCompareKeepsOnlyEligibleUniqueCandidatesAcrossRulesAndProvider() {
        var first = new Candidate(new UUID(0, 1), 2, "Arrays", Difficulty.EASY, List.of("array"), List.of("JAVA"), NOW);
        var second = new Candidate(new UUID(0, 2), 1, "Hash tables", Difficulty.EASY, List.of("hash-table"), List.of("JAVA"), NOW);
        var solved = new Candidate(new UUID(0, 3), 1, "Already solved", Difficulty.EASY, List.of("array"), List.of("JAVA"), NOW);
        var baseline = new CandidateRanker().rank(List.of(solved, second, first), Set.of(first.problemId(), second.problemId()),
                List.of(SkillProfiles.score(ARRAYS, null), SkillProfiles.score(HASH, null)), List.of("array"), null, NOW);
        assertThat(baseline).extracting(Choice::problemId).containsExactly(first.problemId(), second.problemId());
        var input = new RecommendationProvider.Input(List.of(), List.of(
                new RecommendationProvider.Option(first.problemId(), first.difficulty(), first.skillIds()),
                new RecommendationProvider.Option(second.problemId(), second.difficulty(), second.skillIds())), 10);
        var output = json.createObjectNode();
        var items = output.putArray("items");
        items.addObject().put("problemId", second.problemId().toString()).put("skillId", "hash-table").put("reason", "VARIETY");
        assertThat(RankingOutput.validate(output, baseline, input)).extracting(Choice::problemId)
                .containsExactly(second.problemId(), first.problemId());
        items.addObject().put("problemId", second.problemId().toString()).put("skillId", "hash-table").put("reason", "VARIETY");
        assertThat(RankingOutput.validate(output, baseline, input)).isEmpty();
        items.remove(1);
        ((com.fasterxml.jackson.databind.node.ObjectNode) items.get(0)).put("problemId", solved.problemId().toString());
        assertThat(RankingOutput.validate(output, baseline, input)).isEmpty();
        ((com.fasterxml.jackson.databind.node.ObjectNode) items.get(0)).put("problemId", second.problemId().toString()).put("reason", "https://example.invalid");
        assertThat(RankingOutput.validate(output, baseline, input)).isEmpty();
    }
}
