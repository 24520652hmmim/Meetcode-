package com.meetcode.submission.integration.messaging;

import com.meetcode.submission.domain.SubmissionTypes.*;
import java.time.Instant;
import java.util.*;

public final class Events {
    private Events() {}
    public static final String REQUESTED="submission.requested.v1", GRADED="submission.graded.v1";
    public static final String STARTED="evaluation.started.v1", COMPLETED="evaluation.completed.v1";
    public static final String SUBMISSION_EXCHANGE="submission.events", EVALUATION_EXCHANGE="evaluation.events";
    public static final String RESULTS_QUEUE="submission.evaluation.v1";
    public record Requested(int schemaVersion,UUID eventId,UUID correlationId,UUID submissionId,UUID attemptId,
            String problemId,long problemVersion,Language language,Instant submittedAt) {}
    public record Started(int schemaVersion,UUID eventId,UUID correlationId,UUID submissionId,UUID attemptId,Instant startedAt) {}
    public record CaseResult(int caseIndex,Visibility visibility,Status verdict,Long executionTimeMs,Long memoryUsedKb) {}
    public record Completed(int schemaVersion,UUID eventId,UUID correlationId,UUID submissionId,UUID attemptId,
            Status verdict,Integer passedTestCases,Integer totalTestCases,Long executionTimeMs,Long memoryUsedKb,
            Instant completedAt,FailureCode failureCode,List<CaseResult> caseResults) {
        public Completed { caseResults=caseResults==null?List.of():List.copyOf(caseResults); }
    }
    public record Graded(int schemaVersion,UUID eventId,UUID submissionId,UUID userId,String problemId,
            long problemVersion,Status verdict,Difficulty difficulty,List<String> skillIds,Instant submittedAt,Instant gradedAt) {}
}
