package com.meetcode.evaluation.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Evaluation {
    private Evaluation() {}

    public enum Language { PYTHON, CPP, JAVA }
    public enum Mode { EXACT, TRIM_TRAILING_WHITESPACE }
    public enum Visibility { PUBLIC, HIDDEN }
    public enum Verdict {
        ACCEPTED, WRONG_ANSWER, TIME_LIMIT_EXCEEDED, MEMORY_LIMIT_EXCEEDED,
        COMPILATION_ERROR, RUNTIME_ERROR, SYSTEM_ERROR
    }
    public enum FailureCode { INTERNAL_FAILURE, ARTIFACT_UNAVAILABLE, EXECUTION_INFRASTRUCTURE_ERROR }

    public record Job(int schemaVersion, UUID eventId, UUID correlationId, UUID submissionId,
                      UUID attemptId, String problemId, long problemVersion, Language language, Instant submittedAt) {}
    public record ExecutionData(UUID submissionId, UUID attemptId, String problemId, long problemVersion,
                                Language language, String sourceCode, String sourceSha256,
                                int timeLimitMs, int memoryLimitMb) {
        @Override public String toString() { return "ExecutionData[redacted]"; }
    }
    public record Case(String testCaseId, Visibility visibility, int order,
                       String inputSha256, String outputSha256, long inputBytes, long outputBytes) {}
    public record Manifest(String problemId, long problemVersion, Mode comparisonMode, int timeLimitMs,
                           int memoryLimitMb, List<Language> languages, String checksum, List<Case> manifest) {
        public Manifest {
            languages = List.copyOf(languages);
            manifest = List.copyOf(manifest);
        }
    }
    public record Limits(int timeMs, int memoryMb) {
        public Limits {
            if (timeMs < 100 || timeMs > 10000 || memoryMb < 32 || memoryMb > 1024) {
                throw new Failure(FailureCode.ARTIFACT_UNAVAILABLE);
            }
        }
    }
    public record Result(Verdict verdict, Integer passed, Integer total, Long runtimeMs, Long memoryKb,
                         FailureCode failureCode) {
        public static Result systemError(FailureCode code) {
            return new Result(Verdict.SYSTEM_ERROR, null, null, null, null, code);
        }
    }
    public static final class Failure extends RuntimeException {
        private final FailureCode code;

        public Failure(FailureCode code) {
            super(code.name());
            this.code = code;
        }

        public FailureCode code() { return code; }
    }
}
