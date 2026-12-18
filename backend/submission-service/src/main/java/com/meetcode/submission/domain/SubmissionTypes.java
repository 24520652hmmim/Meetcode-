package com.meetcode.submission.domain;
public final class SubmissionTypes {
    private SubmissionTypes() {}
    public enum Language { PYTHON, CPP, JAVA }
    public enum Difficulty { EASY, MEDIUM, HARD }
    public enum Status {
        PENDING, QUEUED, RUNNING, ACCEPTED, WRONG_ANSWER, TIME_LIMIT_EXCEEDED,
        MEMORY_LIMIT_EXCEEDED, COMPILATION_ERROR, RUNTIME_ERROR, SYSTEM_ERROR;
        public boolean terminal() { return this!=PENDING && this!=QUEUED && this!=RUNNING; }
        public boolean learnerJudged() { return terminal() && this!=SYSTEM_ERROR; }
    }
    public enum Visibility { PUBLIC, HIDDEN }
    public enum FailureCode { WORKER_UNAVAILABLE, INTERNAL_FAILURE, ARTIFACT_UNAVAILABLE, EXECUTION_INFRASTRUCTURE_ERROR }
}
