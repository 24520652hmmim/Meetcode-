package com.meetcode.common;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Private wire contract between Battle and Submission. Contains no learner source. */
public final class BattleContract {
    private BattleContract() {}
    private static final Set<String> LANGUAGES = Set.of("PYTHON", "CPP", "JAVA");
    private static final Set<String> DIFFICULTIES = Set.of("EASY", "MEDIUM", "HARD");
    private static final Set<String> STATUSES = Set.of("PENDING", "QUEUED", "RUNNING", "ACCEPTED",
            "WRONG_ANSWER", "TIME_LIMIT_EXCEEDED", "MEMORY_LIMIT_EXCEEDED", "COMPILATION_ERROR",
            "RUNTIME_ERROR", "SYSTEM_ERROR");

    public record PublicExample(String input, String expectedOutput, String explanation) {}

    public record Problem(String id, long version, String title, String difficulty, List<String> skillIds,
                          List<String> languages, int timeLimitMs, int memoryLimitMb, String statement, String constraints,
                          List<PublicExample> examples) {
        public Problem {
            skillIds = List.copyOf(skillIds);
            languages = List.copyOf(languages);
            examples = examples == null ? null : List.copyOf(examples);
            if (id == null || version < 1 || title == null || difficulty == null || !DIFFICULTIES.contains(difficulty)
                    || skillIds.isEmpty() || skillIds.size() > 10 || languages.isEmpty() || languages.size() > 3
                    || !LANGUAGES.containsAll(languages)
                    || statement == null || constraints == null || timeLimitMs < 100 || timeLimitMs > 10000 || memoryLimitMb < 32 || memoryLimitMb > 1024) {
                throw new IllegalArgumentException("Invalid battle problem metadata");
            }
        }

        public Problem(String id, long version, String title, String difficulty, List<String> skillIds,
                       List<String> languages, int timeLimitMs, int memoryLimitMb, String statement, String constraints) {
            this(id, version, title, difficulty, skillIds, languages, timeLimitMs, memoryLimitMb, statement, constraints, null);
        }

        public Problem admissionMetadata() {
            return examples == null ? this
                    : new Problem(id, version, title, difficulty, skillIds, languages, timeLimitMs, memoryLimitMb, statement, constraints);
        }
    }

    public record Check(UUID userId, String problemId, String language) {}
    public record Admission(UUID battleId, UUID userId, Instant deadline, Problem problem) {}
    public record Job(UUID id, UUID battleId, UUID userId, String problemId, long problemVersion,
                      String status, Instant submittedAt, Long executionTimeMs, Long memoryUsedKb) {
        public Job {
            Objects.requireNonNull(id);
            Objects.requireNonNull(battleId);
            Objects.requireNonNull(userId);
            Objects.requireNonNull(problemId);
            Objects.requireNonNull(submittedAt);
            if (problemVersion < 1 || status == null || !STATUSES.contains(status)
                    || (executionTimeMs != null && executionTimeMs < 0)
                    || (memoryUsedKb != null && memoryUsedKb < 0))
                throw new IllegalArgumentException("Invalid battle submission snapshot");
        }
    }
    public record Snapshot(boolean sealed, List<Job> jobs) {
        public Snapshot { jobs = List.copyOf(jobs); }
    }
}
