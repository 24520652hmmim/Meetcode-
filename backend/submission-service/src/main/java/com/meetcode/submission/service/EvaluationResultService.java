package com.meetcode.submission.service;

import com.meetcode.common.BattleSubmissionStatusHint;
import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.integration.messaging.*;
import com.meetcode.submission.integration.messaging.Events.*;
import com.meetcode.submission.integration.messaging.EvaluationProtocol.*;
import com.meetcode.submission.repository.SubmissionRepository;
import com.meetcode.submission.outbox.OutboxRepository;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EvaluationResultService {
    public enum Outcome { STARTED, COMPLETED, DUPLICATE, STALE_ATTEMPT, LATE_STARTED, CONFLICT }
    private static final String CONSUMER="submission-evaluation-v1";
    private final SubmissionRepository submissions;private final OutboxRepository outbox;
    private final JdbcTemplate jdbc;private final EvaluationProtocol protocol;private final Clock clock;
    public EvaluationResultService(SubmissionRepository submissions,OutboxRepository outbox,JdbcTemplate jdbc,EvaluationProtocol protocol,Clock clock) {
        this.submissions=submissions;this.outbox=outbox;this.jdbc=jdbc;this.protocol=protocol;this.clock=clock;
    }
    @Transactional(timeout=10)
    public Outcome apply(Delivery delivery) {
        jdbc.execute("SET LOCAL lock_timeout = '3s'");
        var row=submissions.find(delivery.submissionId(),true).orElseThrow(Invalid::new);
        var recorded=jdbc.queryForList("SELECT payload_hash FROM app.processed_messages WHERE consumer_name=? AND event_id=?",CONSUMER,delivery.eventId());
        if(!recorded.isEmpty()) {
            if(delivery.fingerprint().equals(recorded.getFirst().get("payload_hash"))) return Outcome.DUPLICATE;
            jdbc.update("UPDATE app.processed_messages SET conflict_count=conflict_count+1,last_conflict_at=clock_timestamp() WHERE consumer_name=? AND event_id=?",CONSUMER,delivery.eventId());
            return Outcome.CONFLICT;
        }
        Outcome outcome;
        if(!row.attemptId().equals(delivery.attemptId())) outcome=Outcome.STALE_ATTEMPT;
        else if(delivery.event() instanceof Started started) {
            if(started.startedAt().isAfter(clock.instant().plusSeconds(300)) || started.startedAt().isBefore(row.submittedAt().minusSeconds(300))) throw new Invalid();
            if(row.status().terminal()) outcome=Outcome.LATE_STARTED;
            else if(row.status()==Status.RUNNING) outcome=Outcome.DUPLICATE;
            else {
                jdbc.update("UPDATE app.submissions SET status='RUNNING',started_at=coalesce(started_at,?),updated_at=?,row_version=row_version+1 WHERE id=?",
                        Timestamp.from(clock.instant()),Timestamp.from(clock.instant()),row.id());outcome=Outcome.STARTED;
                outbox.battleStatus(row.battleId(), row.id(), started.correlationId(), BattleSubmissionStatusHint.RUNNING);
            }
        } else {
            Completed completed=(Completed)delivery.event();
            if(completed.completedAt().isAfter(clock.instant().plusSeconds(300)) || completed.completedAt().isBefore(row.submittedAt().minusSeconds(300))) throw new Invalid();
            String fingerprint=protocol.resultFingerprint(completed);
            if(row.status().terminal()) {
                String canonical=jdbc.queryForObject("SELECT result_fingerprint FROM app.submission_results WHERE submission_id=?",String.class,row.id());
                outcome=fingerprint.equals(canonical)?Outcome.DUPLICATE:Outcome.CONFLICT;
            } else {
                var now=clock.instant();var time=Timestamp.from(now);
                jdbc.update("INSERT INTO app.submission_results(submission_id,attempt_id,verdict,passed_test_cases,total_test_cases,execution_time_ms,memory_used_kb,failure_code,result_fingerprint,created_at) VALUES(?,?,?,?,?,?,?,?,?,?)",
                        row.id(),row.attemptId(),completed.verdict().name(),completed.passedTestCases(),completed.totalTestCases(),completed.executionTimeMs(),completed.memoryUsedKb(),completed.failureCode()==null?null:completed.failureCode().name(),fingerprint,time);
                for(var item:completed.caseResults()) jdbc.update("INSERT INTO app.test_case_results(submission_id,case_index,visibility,verdict,execution_time_ms,memory_used_kb) VALUES(?,?,?,?,?,?)",
                        row.id(),item.caseIndex(),item.visibility().name(),item.verdict().name(),item.executionTimeMs(),item.memoryUsedKb());
                jdbc.update("UPDATE app.submissions SET status=?,graded_at=?,updated_at=?,row_version=row_version+1 WHERE id=?",completed.verdict().name(),time,time,row.id());
                outbox.battleStatus(row.battleId(), row.id(), completed.correlationId(), BattleSubmissionStatusHint.COMPLETED);
                if(completed.verdict().learnerJudged()) {
                    UUID event=UUID.randomUUID();
                    outbox.insert(row.id(),event,delivery.correlationId(),Events.GRADED,new Graded(1,event,row.id(),row.userId(),row.problemId(),row.problemVersion(),completed.verdict(),row.difficulty(),row.skillIds(),row.submittedAt(),now));
                }
                outcome=Outcome.COMPLETED;
            }
        }
        jdbc.update("INSERT INTO app.processed_messages(consumer_name,event_id,payload_hash,submission_id,processed_at,outcome) VALUES(?,?,?,?,?,?)",
                CONSUMER,delivery.eventId(),delivery.fingerprint(),delivery.submissionId(),Timestamp.from(clock.instant()),outcome.name());
        return outcome;
    }
}
