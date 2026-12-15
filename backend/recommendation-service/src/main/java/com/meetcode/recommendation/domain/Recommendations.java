package com.meetcode.recommendation.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Recommendations {
    public static final int ALGORITHM = 1;
    public static final int MAX_ITEMS = 10;
    public static final int MAX_MODEL_CANDIDATES = 20;
    public static final String SKILL_ID = "[a-z0-9]+(?:-[a-z0-9]+)*";
    private Recommendations() {}

    public enum Difficulty { EASY, MEDIUM, HARD }
    public enum Tier { FUNDAMENTAL, INTERMEDIATE, ADVANCED }
    public enum Verdict { ACCEPTED, WRONG_ANSWER, TIME_LIMIT_EXCEEDED, MEMORY_LIMIT_EXCEEDED, COMPILATION_ERROR, RUNTIME_ERROR }
    public enum State { PENDING, RUNNING, READY, FAILED, STALE }
    public enum Source { RULE_BASED, AI_RERANKED }
    public enum Action { CLICKED, DISMISSED, COMPLETED }

    public record Graded(int schemaVersion, UUID eventId, UUID submissionId, UUID userId, UUID problemId,
                         long problemVersion, Verdict verdict, Difficulty difficulty, List<String> skillIds,
                         Instant submittedAt, Instant gradedAt) {}
    public record Tag(String id, String label, Tier tier, boolean active) {}
    public record Counts(String skillId, long attempted, long solved, long easy, long medium, long hard,
                         long attempts, long accepted, Instant lastActivity) {}
    public record Skill(String skillId, String label, long solvedCount, long attemptedCount, long easySolved,
                        long mediumSolved, long hardSolved, long attempts, long acceptedAttempts, Integer masteryScore,
                        double confidence, String state, Instant lastActivityAt) {}
    public record Group(Tier tier, List<Skill> skills) {}
    public record SkillProfile(long profileVersion, int scoringVersion, List<Group> groups) {}
    public record Candidate(UUID problemId, long problemVersion, String title, Difficulty difficulty,
                            List<String> skillIds, List<String> languages, Instant publishedAt) {}
    public record Page(List<Candidate> items, boolean hasNext, String catalogVersion) {}
    public record Pool(List<Candidate> candidates, String version) {}
    public record Choice(UUID problemId, long problemVersion, String skillId, String reason, double score) {}
    public record Item(UUID problemId, long problemVersion, String title, Difficulty difficulty, String skillId,
                       String reason, List<String> skillIds, List<String> languages) {}
    public record Run(UUID id, UUID user, long profileVersion, int algorithm, List<String> goals, Difficulty difficulty,
                      State status, Source source, String model, String catalogVersion, Instant createdAt, Instant generatedAt,
                      Instant expiresAt, UUID lease, String failureCode) {}
    public record RunStatus(UUID runId, State status, long profileVersion, Instant createdAt, String failureCode) {}
    public record Snapshot(UUID runId, long profileVersion, String status, boolean stale, Source source, String model,
                           Instant generatedAt, Instant expiresAt, List<Item> items) {}
}
