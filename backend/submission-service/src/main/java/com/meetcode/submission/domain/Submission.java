package com.meetcode.submission.domain;
import jakarta.persistence.*;
import java.util.*;
import java.time.Instant;
import com.meetcode.submission.domain.SubmissionTypes.*;

@Entity @Table(name="submissions",schema="app") @org.hibernate.annotations.Immutable
public class Submission {
    @Id private UUID id;
    @Column(name="user_id") private UUID userId;
    @Column(name="problem_id",length=256) private String problemId;
    @Column(name="problem_version") private long problemVersion;
    @Enumerated(EnumType.STRING) @Column(length=16) private Difficulty difficulty;
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON) @Column(name="skill_ids",columnDefinition="jsonb") private List<String> skillIds;
    @Enumerated(EnumType.STRING) @Column(length=16) private Language language;
    @Column(name="source_code",columnDefinition="text") private String sourceCode;
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.CHAR) @Column(name="source_sha256",columnDefinition="char(64)",length=64) private String sourceSha256;
    @Column(name="battle_id") private UUID battleId;
    @Enumerated(EnumType.STRING) @Column(length=32) private Status status;
    @Column(name="attempt_id") private UUID attemptId;
    @Column(name="time_limit_ms") private int timeLimitMs;
    @Column(name="memory_limit_mb") private int memoryLimitMb;
    @Column(name="submitted_at") private Instant submittedAt;
    @Column(name="queued_at") private Instant queuedAt;
    @Column(name="started_at") private Instant startedAt;
    @Column(name="graded_at") private Instant gradedAt;
    @Column(name="updated_at") private Instant updatedAt;
    @Version @Column(name="row_version") private long rowVersion;
    protected Submission() {}
    public Submission(UUID id, UUID userId, String problemId, long problemVersion, Difficulty difficulty, List<String> skillIds, Language language, String sourceCode, String sourceSha256, UUID battleId, Status status, UUID attemptId, int timeLimitMs, int memoryLimitMb, Instant submittedAt, Instant queuedAt, Instant startedAt, Instant gradedAt, Instant updatedAt, long rowVersion) {
        this.id=id;
        this.userId=userId;
        this.problemId=problemId;
        this.problemVersion=problemVersion;
        this.difficulty=difficulty;
        this.skillIds=skillIds;
        this.language=language;
        this.sourceCode=sourceCode;
        this.sourceSha256=sourceSha256;
        this.battleId=battleId;
        this.status=status;
        this.attemptId=attemptId;
        this.timeLimitMs=timeLimitMs;
        this.memoryLimitMb=memoryLimitMb;
        this.submittedAt=submittedAt;
        this.queuedAt=queuedAt;
        this.startedAt=startedAt;
        this.gradedAt=gradedAt;
        this.updatedAt=updatedAt;
        this.rowVersion=rowVersion;
    }
    public UUID id() { return id; }
    public UUID userId() { return userId; }
    public String problemId() { return problemId; }
    public long problemVersion() { return problemVersion; }
    public Difficulty difficulty() { return difficulty; }
    public List<String> skillIds() { return skillIds; }
    public Language language() { return language; }
    public String sourceCode() { return sourceCode; }
    public String sourceSha256() { return sourceSha256; }
    public UUID battleId() { return battleId; }
    public Status status() { return status; }
    public UUID attemptId() { return attemptId; }
    public int timeLimitMs() { return timeLimitMs; }
    public int memoryLimitMb() { return memoryLimitMb; }
    public Instant submittedAt() { return submittedAt; }
    public Instant queuedAt() { return queuedAt; }
    public Instant startedAt() { return startedAt; }
    public Instant gradedAt() { return gradedAt; }
    public Instant updatedAt() { return updatedAt; }
    public long rowVersion() { return rowVersion; }
    @Override public String toString() { return "Submission[redacted]"; }
}
