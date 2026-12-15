package com.meetcode.submission.service;

import com.meetcode.common.BattleSubmissionStatusHint;
import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.domain.*;
import com.meetcode.submission.domain.SubmissionTypes.Status;
import com.meetcode.submission.dto.SubmissionDtos.*;
import com.meetcode.submission.repository.SubmissionRepository;
import com.meetcode.submission.outbox.OutboxRepository;
import com.meetcode.submission.integration.messaging.Events;
import com.meetcode.submission.exception.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubmissionAcceptanceWriter {
    private final SubmissionRepository submissions;private final SubmissionQuota quota;private final OutboxRepository outbox;
    private final EvaluationQueueCapacity capacity;
    private final BattleSubmissionLedger battleLedger;
    private final JdbcTemplate jdbc;private final Clock clock;private final SubmissionSettings settings;
    public SubmissionAcceptanceWriter(SubmissionRepository submissions,SubmissionQuota quota,OutboxRepository outbox,JdbcTemplate jdbc,Clock clock,SubmissionSettings settings,EvaluationQueueCapacity capacity,BattleSubmissionLedger battleLedger) {
        this.submissions=submissions;this.quota=quota;this.outbox=outbox;this.jdbc=jdbc;this.clock=clock;this.settings=settings;this.capacity=capacity;this.battleLedger=battleLedger;
    }
    public static Accepted replay(SubmissionRepository.Replay replay,String fingerprint) {
        if(!replay.fingerprint().equals(fingerprint)) throw new ApiException(409,"IDEMPOTENCY_CONFLICT","Idempotency key was used for different content");
        return replay.acceptance();
    }
    @Transactional(timeout=10)
    public Accepted accept(UUID user,Create body,Metadata metadata,String key,String fingerprint,String sourceHash,UUID correlation,Instant battleDeadline) {
        jdbc.execute("SET LOCAL lock_timeout = '3s'");
        if(key!=null) {
            // Short transaction-only lock; no HTTP/Rabbit I/O occurs under it.
            jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",user+":"+key);
            var existing=submissions.replay(user,key);if(existing.isPresent()) return replay(existing.get(),fingerprint);
        }
        if(outbox.backlog()>=settings.outboxMaxBacklog() || outbox.oldestAgeSeconds()>settings.outboxMaxAgeSeconds())
            throw new ApiException(503,"SUBMISSION_CAPACITY_EXCEEDED","Durable backlog capacity exceeded");
        capacity.requireCapacity();
        quota.consume(user);
        Instant now=body.battleId()==null ? clock.instant() : battleLedger.acceptanceTime(body.battleId(), battleDeadline);UUID id=UUID.randomUUID(),attempt=UUID.randomUUID(),event=UUID.randomUUID();
        var row=new Submission(id,user,metadata.problemId(),metadata.problemVersion(),metadata.difficulty(),metadata.skillIds(),body.language(),body.sourceCode(),sourceHash,body.battleId(),Status.PENDING,attempt,metadata.timeLimitMs(),metadata.memoryLimitMb(),now,null,null,null,now,0);
        submissions.insert(row);submissions.idempotency(user,key,fingerprint,id,now);
        outbox.insert(id,event,correlation,Events.REQUESTED,new Events.Requested(1,event,correlation,id,attempt,metadata.problemId(),metadata.problemVersion(),body.language(),now));
        outbox.battleStatus(row.battleId(), id, correlation, BattleSubmissionStatusHint.PENDING);
        return new Accepted(id,metadata.problemId(),metadata.problemVersion(),Status.PENDING,now);
    }
}
