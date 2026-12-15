package com.meetcode.submission.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.BattleSubmissionStatusHint;
import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.integration.messaging.Events;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class OutboxRepository {
    public record Claim(UUID eventId,UUID aggregateId,String type,String routingKey,String payload,UUID correlationId,UUID leaseToken,int attempts) {
        @Override public String toString() { return "OutboxClaim[redacted]"; }
    }
    private final JdbcTemplate jdbc;private final ObjectMapper mapper;private final Clock clock;
    private final TransactionTemplate transactions;private final SubmissionSettings settings;
    private final boolean battleRealtime;
    private final String owner=UUID.randomUUID().toString();
    public OutboxRepository(JdbcTemplate jdbc,ObjectMapper mapper,Clock clock,PlatformTransactionManager manager,SubmissionSettings settings,
                            @Value("${BATTLE_REALTIME_ENABLED:false}") boolean battleRealtime) {
        this.jdbc=jdbc;this.mapper=mapper;this.clock=clock;this.transactions=new TransactionTemplate(manager);this.settings=settings;
        transactions.setTimeout(10);
        this.battleRealtime=battleRealtime;
    }
    public void insert(UUID aggregate,UUID event,UUID correlation,String type,Object payload) {
        if(!Set.of(Events.REQUESTED,Events.GRADED).contains(type) && !BattleSubmissionStatusHint.ROUTES.contains(type))
            throw new IllegalArgumentException("Unsupported outbox event type");
        try {
            String json=mapper.writeValueAsString(payload);
            if(json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>settings.maxEventBytes()) throw new IllegalArgumentException("Event exceeds configured size");
            var now=Timestamp.from(clock.instant());
            jdbc.update("INSERT INTO app.outbox_events(event_id,aggregate_id,event_type,schema_version,routing_key,payload,correlation_id,status,next_attempt_at,created_at) VALUES(?,?,?,1,?,?::jsonb,?,'NEW',?,?)",
                    event,aggregate,type,type,json,correlation,now,now);
        } catch(java.io.IOException failure) { throw new IllegalStateException("Event serialization failed"); }
    }
    public void battleStatus(UUID battle, UUID submission, UUID correlation, String route) {
        if (!battleRealtime || battle == null) return;
        UUID event = UUID.randomUUID();
        insert(submission, event, correlation, route, new BattleSubmissionStatusHint(1, event, submission));
    }
    public long backlog() { return Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM app.outbox_events WHERE status<>'PUBLISHED'",Long.class)); }
    public long failed() { return Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM app.outbox_events WHERE status='FAILED'",Long.class)); }
    public long oldestAgeSeconds() { return Objects.requireNonNull(jdbc.queryForObject("SELECT coalesce(greatest(0,extract(epoch FROM clock_timestamp()-min(created_at))),0)::bigint FROM app.outbox_events WHERE status<>'PUBLISHED'",Long.class)); }
    public Optional<Claim> claim() {
        return transactions.execute(status -> {
            jdbc.execute("SET LOCAL lock_timeout = '3s'");
            jdbc.update("UPDATE app.outbox_events SET status='FAILED',last_error='LEASE_EXHAUSTED',lease_owner=NULL,lease_until=NULL,lease_token=NULL WHERE event_id IN (SELECT event_id FROM app.outbox_events WHERE status='IN_FLIGHT' AND lease_until<clock_timestamp() AND attempt_count>=? ORDER BY created_at LIMIT ? FOR UPDATE SKIP LOCKED)",settings.outboxMaxAttempts(),settings.outboxBatchSize());
            UUID token=UUID.randomUUID();
            var rows=jdbc.query("UPDATE app.outbox_events SET status='IN_FLIGHT',attempt_count=attempt_count+1,lease_owner=?,lease_token=?,lease_until=clock_timestamp()+make_interval(secs=>?) WHERE event_id=(SELECT event_id FROM app.outbox_events WHERE ((status='NEW' AND next_attempt_at<=clock_timestamp()) OR (status='IN_FLIGHT' AND lease_until<clock_timestamp())) AND attempt_count<? ORDER BY created_at,event_id LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING event_id,aggregate_id,event_type,routing_key,payload::text,correlation_id,lease_token,attempt_count",
                    (rs,index) -> new Claim(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5),rs.getObject(6,UUID.class),rs.getObject(7,UUID.class),rs.getInt(8)),owner,token,settings.outboxLeaseSeconds(),settings.outboxMaxAttempts());
            return rows.stream().findFirst();
        });
    }
    public boolean published(Claim row) {
        Boolean result=transactions.execute(status -> {
            jdbc.execute("SET LOCAL lock_timeout = '3s'");
            int changed=jdbc.update("UPDATE app.outbox_events SET status='PUBLISHED',published_at=clock_timestamp(),lease_owner=NULL,lease_until=NULL,lease_token=NULL,last_error=NULL WHERE event_id=? AND status='IN_FLIGHT' AND lease_token=?",row.eventId(),row.leaseToken());
            if(changed==1 && Events.REQUESTED.equals(row.type())) {
                var battles = jdbc.query("""
                        UPDATE app.submissions SET status='QUEUED',queued_at=clock_timestamp(),
                            updated_at=clock_timestamp(),row_version=row_version+1
                        WHERE id=? AND status='PENDING' RETURNING battle_id
                        """, (record, index) -> record.getObject("battle_id", UUID.class), row.aggregateId());
                if (!battles.isEmpty()) battleStatus(battles.getFirst(), row.aggregateId(), row.correlationId(), BattleSubmissionStatusHint.QUEUED);
            }
            return changed==1;
        });
        return Boolean.TRUE.equals(result);
    }
    public void failed(Claim row,String safeCode) {
        long base=Math.min(60,1L<<Math.min(6,Math.max(0,row.attempts()-1)));
        long delay=Math.min(60,base+java.util.concurrent.ThreadLocalRandom.current().nextLong(Math.max(1,base/4+1)));
        transactions.executeWithoutResult(status -> jdbc.update("UPDATE app.outbox_events SET status=CASE WHEN attempt_count>=? THEN 'FAILED' ELSE 'NEW' END,next_attempt_at=clock_timestamp()+make_interval(secs=>?),last_error=?,lease_owner=NULL,lease_until=NULL,lease_token=NULL WHERE event_id=? AND status='IN_FLIGHT' AND lease_token=?",
                settings.outboxMaxAttempts(),delay,safeCode,row.eventId(),row.leaseToken()));
    }
    public void cleanRateWindows() {
        transactions.executeWithoutResult(status -> jdbc.update("DELETE FROM app.submission_rate_limits WHERE (user_id,window_start) IN (SELECT user_id,window_start FROM app.submission_rate_limits WHERE window_start<clock_timestamp()-make_interval(secs=>?) ORDER BY window_start LIMIT 1000)",settings.rateWindowSeconds()*2));
    }
}
