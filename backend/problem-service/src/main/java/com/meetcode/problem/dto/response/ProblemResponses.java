package com.meetcode.problem.dto.response;

import com.meetcode.common.PageResponse;
import com.meetcode.problem.domain.ProblemModels.*;
import java.time.Instant;
import java.util.List;

// Public and worker contracts are explicit allowlists: persistence records are never controller bodies.
public final class ProblemResponses {
    private ProblemResponses() {}
    public record Skill(String id, String label, Tier tier, boolean active) {}
    public record Summary(String id, String slug, long version, String title, Difficulty difficulty,
            List<String> skillIds, List<Language> languages, Instant publishedAt) {}
    public record Example(String input, String expectedOutput, String explanation) {}
    public record Detail(String id, String slug, long version, String title, String statement,
            String constraints, Difficulty difficulty, List<SkillSnapshot> skills, List<Language> languages,
            int timeLimitMs, int memoryLimitMb, List<Example> examples) {}
    public record Template(String problemId, long version, Language language, String code) {}
    public record DraftContent(String title, String statement, String constraints, Difficulty difficulty,
            List<String> skillIds, List<Language> languages, java.util.Map<Language,String> templates,
            int timeLimitMs, int memoryLimitMb, ComparisonMode comparisonMode) {}
    public record AdminProblem(String id, String slug, Lifecycle status, long draftRevision,
            DraftContent draft, List<String> testCaseIds, Long publishedVersion, Instant createdAt, Instant updatedAt) {}
    public record AttachedCase(String testCaseId, Visibility visibility, long draftRevision) {}
    public record Published(String problemId, long version, long draftRevision, String checksum) {}
    public record SubmissionMetadata(String problemId, long problemVersion, Difficulty difficulty,
            List<String> skillIds, List<Language> languages, int timeLimitMs, int memoryLimitMb) {}
    public record WorkerCase(String testCaseId, Visibility visibility, int order,
            String inputSha256, String outputSha256, long inputBytes, long outputBytes) {}
    public record EvaluationData(String problemId, long problemVersion, ComparisonMode comparisonMode,
            int timeLimitMs, int memoryLimitMb, List<Language> languages, String checksum, List<WorkerCase> manifest) {}
    public record Candidate(String problemId, long problemVersion, String title, Difficulty difficulty,
            List<String> skillIds, List<Language> languages, Instant publishedAt) {}
    public record CandidatePage(List<Candidate> items,int page,int size,long totalElements,int totalPages,boolean hasNext,boolean hasPrevious,String catalogVersion) {}
}
