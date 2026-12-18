package com.meetcode.submission.dto;

import com.meetcode.submission.domain.SubmissionTypes.*;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class SubmissionDtos {
    private SubmissionDtos() {}
    public record Create(@NotBlank @Size(max=256) String problemId,@NotNull Language language,
            @NotBlank String sourceCode,UUID battleId) {
        public Create {
            // Phase03 currently guarantees UUID IDs; retain opaque IDs otherwise for compatible future adapters.
            if(problemId!=null && problemId.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
                problemId=problemId.toLowerCase(java.util.Locale.ROOT);
        }
        @Override public String toString() { return "SubmissionCreate[redacted]"; }
    }
    public record Metadata(String problemId,long problemVersion,Difficulty difficulty,List<String> skillIds,
            List<Language> languages,int timeLimitMs,int memoryLimitMb) {}
    public record Accepted(UUID submissionId,String problemId,long problemVersion,Status status,Instant submittedAt) {}
    public record Detail(UUID id,String problemId,long problemVersion,Language language,Status status,
            Status verdict,Integer passedTestCases,Integer totalTestCases,Long executionTimeMs,Long memoryUsedKb,
            Instant submittedAt,Instant queuedAt,Instant startedAt,Instant gradedAt,String sourceCode) {
        @Override public String toString() { return "SubmissionDetail[redacted]"; }
    }
    public record History(UUID id,String problemId,long problemVersion,Language language,Status status,Instant submittedAt,Instant gradedAt) {}
    public record ExecutionData(UUID submissionId,UUID attemptId,String problemId,long problemVersion,Language language,
            String sourceCode,String sourceSha256,int timeLimitMs,int memoryLimitMb) {
        @Override public String toString() { return "ExecutionData[redacted]"; }
    }
}
