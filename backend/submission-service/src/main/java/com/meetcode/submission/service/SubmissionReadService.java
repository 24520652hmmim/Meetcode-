package com.meetcode.submission.service;

import com.meetcode.common.PageResponse;
import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.dto.SubmissionDtos.*;
import com.meetcode.submission.repository.SubmissionRepository;
import com.meetcode.submission.exception.ApiException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@org.springframework.transaction.annotation.Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class SubmissionReadService {
    private final SubmissionRepository submissions;private final JdbcTemplate jdbc;
    public SubmissionReadService(SubmissionRepository submissions,JdbcTemplate jdbc) { this.submissions=submissions;this.jdbc=jdbc; }
    public Detail detail(UUID user,UUID id,boolean source) {
        var row=submissions.owner(id,user,source).orElseThrow(() -> new ApiException(404,"SUBMISSION_NOT_FOUND","Submission not found"));
        var results=jdbc.queryForList("SELECT verdict,passed_test_cases,total_test_cases,execution_time_ms,memory_used_kb FROM app.submission_results WHERE submission_id=?",id);
        java.util.Map<String,Object> result=results.isEmpty()?java.util.Map.of():results.getFirst();
        return new Detail(row.id(),row.problemId(),row.problemVersion(),row.language(),row.status(),
                result.get("verdict")==null?null:Status.valueOf((String)result.get("verdict")),integer(result.get("passed_test_cases")),integer(result.get("total_test_cases")),
                longValue(result.get("execution_time_ms")),longValue(result.get("memory_used_kb")),row.submittedAt(),row.queuedAt(),row.startedAt(),row.gradedAt(),source?row.sourceCode():null);
    }
    private static Integer integer(Object value) { return value instanceof Number n?n.intValue():null; }
    private static Long longValue(Object value) { return value instanceof Number n?n.longValue():null; }
    public PageResponse<History> history(UUID user,String problem,Language language,Status status,int page,int size) {
        SubmissionRules.page(page,size);
        if(problem!=null && (problem.isBlank() || problem.length()>256)) throw new ApiException(400,"VALIDATION_ERROR","Invalid problem filter");
        return submissions.history(user,problem,language,status,page,size);
    }
    public ExecutionData execution(UUID id,UUID attempt) {
        var row=submissions.find(id,false).orElseThrow(() -> new ApiException(404,"SUBMISSION_NOT_FOUND","Submission not found"));
        if(!row.attemptId().equals(attempt)) throw new ApiException(404,"SUBMISSION_NOT_FOUND","Submission attempt not found");
        if(row.status().terminal()) throw new ApiException(409,"SUBMISSION_ALREADY_TERMINAL","Submission is already terminal");
        return new ExecutionData(row.id(),row.attemptId(),row.problemId(),row.problemVersion(),row.language(),row.sourceCode(),row.sourceSha256(),row.timeLimitMs(),row.memoryLimitMb());
    }
}
