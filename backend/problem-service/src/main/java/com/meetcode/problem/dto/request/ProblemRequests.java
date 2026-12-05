package com.meetcode.problem.dto.request;

import com.meetcode.problem.domain.ProblemModels.*;
import jakarta.validation.constraints.*;
import java.util.*;

public final class ProblemRequests {
    private ProblemRequests() {}
    public record Create(@NotBlank String slug, @NotBlank String title, @NotBlank String statement,
            String constraints, @NotNull Difficulty difficulty, @NotNull List<@NotBlank String> skillIds,
            @NotNull List<@NotNull Language> languages, Map<@NotNull Language,@NotNull String> templates, Integer timeLimitMs,
            Integer memoryLimitMb, ComparisonMode comparisonMode) {
        public Content content() {
            return new Content(title, statement, constraints == null ? "" : constraints, difficulty,
                    skillIds, languages, templates == null ? Map.of() : templates,
                    timeLimitMs == null ? 1000 : timeLimitMs, memoryLimitMb == null ? 256 : memoryLimitMb,
                    comparisonMode == null ? ComparisonMode.EXACT : comparisonMode);
        }
    }
    public record Patch(String title, String statement, String constraints, Difficulty difficulty,
            List<@NotBlank String> skillIds, List<@NotNull Language> languages, Map<@NotNull Language,@NotNull String> templates,
            Integer timeLimitMs, Integer memoryLimitMb, ComparisonMode comparisonMode) {
        public Content apply(Content old) {
            return new Content(title == null ? old.title() : title,
                    statement == null ? old.statement() : statement,
                    constraints == null ? old.constraints() : constraints,
                    difficulty == null ? old.difficulty() : difficulty,
                    skillIds == null ? old.skillIds() : skillIds, languages == null ? old.languages() : languages,
                    templates == null ? old.templates() : templates,
                    timeLimitMs == null ? old.timeLimitMs() : timeLimitMs,
                    memoryLimitMb == null ? old.memoryLimitMb() : memoryLimitMb,
                    comparisonMode == null ? old.comparisonMode() : comparisonMode);
        }
    }
    public record CreateSkill(@NotBlank String id, @NotBlank @Size(max=80) String label, @NotNull Tier tier) {}
    public record PatchSkill(@NotBlank @Size(max=80) String label, @NotNull Tier tier) {}
    public record Candidates(List<@NotBlank String> skillIds, List<Difficulty> difficulties, Integer page, Integer size) {
        public Candidates {
            skillIds = skillIds == null ? List.of() : List.copyOf(skillIds);
            difficulties = difficulties == null ? List.of() : List.copyOf(difficulties);
            page = page == null ? 0 : page; size = size == null ? 50 : size;
        }
    }
}
