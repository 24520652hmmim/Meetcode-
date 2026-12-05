package com.meetcode.submission.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.meetcode.submission.domain.Submission;
import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.dto.SubmissionDtos.*;
import com.meetcode.common.PageResponse;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;

@Repository
public class SubmissionRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public SubmissionRepository(JdbcTemplate jdbc,ObjectMapper mapper) { this.jdbc=jdbc; this.mapper=mapper; }
    private Instant instant(ResultSet rs,String column) throws SQLException { var value=rs.getTimestamp(column);return value==null?null:value.toInstant(); }
    public RowMapper<Submission> row() {
        return (rs,index) -> {
            List<String> skills;
            try { skills=mapper.readValue(rs.getString("skill_ids"),new TypeReference<List<String>>(){}); }
            catch(java.io.IOException failure) { throw new IllegalStateException("Stored snapshot is invalid"); }
            return new Submission(rs.getObject("id",UUID.class),rs.getObject("user_id",UUID.class),rs.getString("problem_id"),rs.getLong("problem_version"),
                Difficulty.valueOf(rs.getString("difficulty")),skills,Language.valueOf(rs.getString("language")),rs.getString("source_code"),rs.getString("source_sha256"),
                rs.getObject("battle_id",UUID.class),Status.valueOf(rs.getString("status")),rs.getObject("attempt_id",UUID.class),rs.getInt("time_limit_ms"),rs.getInt("memory_limit_mb"),
                instant(rs,"submitted_at"),instant(rs,"queued_at"),instant(rs,"started_at"),instant(rs,"graded_at"),instant(rs,"updated_at"),rs.getLong("row_version"));
        };
    }
    public Optional<Submission> find(UUID id,boolean lock) {
        return jdbc.query("SELECT * FROM app.submissions WHERE id=?"+(lock?" FOR UPDATE":""),row(),id).stream().findFirst();
    }
    public Optional<Submission> owner(UUID id,UUID user,boolean source) {
        String columns="id,user_id,problem_id,problem_version,difficulty,skill_ids,language,source_sha256,battle_id,status,attempt_id,time_limit_ms,memory_limit_mb,submitted_at,queued_at,started_at,graded_at,updated_at,row_version,"+(source?"source_code":"NULL::text AS source_code");
        return jdbc.query("SELECT "+columns+" FROM app.submissions WHERE id=? AND user_id=?",row(),id,user).stream().findFirst();
    }
    public record Replay(String fingerprint,Accepted acceptance) {}
    public Optional<Replay> replay(UUID user,String key) {
        if(key==null) return Optional.empty();
        return jdbc.query("SELECT k.request_fingerprint,s.id,s.problem_id,s.problem_version,s.submitted_at FROM app.submission_idempotency k JOIN app.submissions s ON s.id=k.submission_id WHERE k.user_id=? AND k.idempotency_key=?",
                (rs,index) -> new Replay(rs.getString(1),new Accepted(rs.getObject(2,UUID.class),rs.getString(3),rs.getLong(4),Status.PENDING,rs.getTimestamp(5).toInstant())),user,key).stream().findFirst();
    }
    public void insert(Submission row) {
        try {
            jdbc.update("INSERT INTO app.submissions(id,user_id,problem_id,problem_version,difficulty,skill_ids,language,source_code,source_sha256,battle_id,status,attempt_id,time_limit_ms,memory_limit_mb,submitted_at,updated_at,row_version) VALUES(?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?,?,0)",
                    row.id(),row.userId(),row.problemId(),row.problemVersion(),row.difficulty().name(),mapper.writeValueAsString(row.skillIds()),row.language().name(),row.sourceCode(),row.sourceSha256(),row.battleId(),row.status().name(),row.attemptId(),row.timeLimitMs(),row.memoryLimitMb(),Timestamp.from(row.submittedAt()),Timestamp.from(row.updatedAt()));
        } catch(java.io.IOException failure) { throw new IllegalStateException("Snapshot serialization failed"); }
    }
    public void idempotency(UUID user,String key,String fingerprint,UUID submission,Instant now) {
        if(key!=null) jdbc.update("INSERT INTO app.submission_idempotency(user_id,idempotency_key,request_fingerprint,submission_id,created_at) VALUES(?,?,?,?,?)",user,key,fingerprint,submission,Timestamp.from(now));
    }
    public PageResponse<History> history(UUID user,String problem,Language language,Status status,int page,int size) {
        StringBuilder where=new StringBuilder(" WHERE user_id=?");List<Object> args=new ArrayList<>(List.of(user));
        if(problem!=null) { where.append(" AND problem_id=?");args.add(problem); }
        if(language!=null) { where.append(" AND language=?");args.add(language.name()); }
        if(status!=null) { where.append(" AND status=?");args.add(status.name()); }
        long total=Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM app.submissions"+where,Long.class,args.toArray()));
        args.add(size);args.add((long)page*size);
        var rows=jdbc.query("SELECT id,problem_id,problem_version,language,status,submitted_at,graded_at FROM app.submissions"+where+" ORDER BY submitted_at DESC,id DESC LIMIT ? OFFSET ?",
                (rs,index) -> new History(rs.getObject(1,UUID.class),rs.getString(2),rs.getLong(3),Language.valueOf(rs.getString(4)),Status.valueOf(rs.getString(5)),rs.getTimestamp(6).toInstant(),instant(rs,"graded_at")),args.toArray());
        return PageResponse.of(rows,page,size,total);
    }
}
