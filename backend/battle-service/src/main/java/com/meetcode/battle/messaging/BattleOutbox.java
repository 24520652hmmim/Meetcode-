package com.meetcode.battle.messaging;

import com.meetcode.battle.config.BattleSettings;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public final class BattleOutbox {
    private static final String KEY = "battle.finalized.v1";
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(BattleOutbox.class);
    private final BattleSettings settings;
    private final JdbcTemplate sql;
    private final RabbitTemplate broker;

    public BattleOutbox(BattleSettings settings, JdbcTemplate sql, RabbitTemplate broker) {
        this.settings = settings;
        this.sql = sql;
        this.broker = broker;
    }

    @Scheduled(fixedDelay = 1000)
    public void relay() {
        if (!settings.enabled()) return;
        for (int i = 0; i < 4; i++) {
            var maybe = claim();
            if (maybe.isEmpty()) return;
            var row = maybe.orElseThrow();
            try {
                publish(row);
                sql.update("""
                        UPDATE app.battle_outbox SET published_at=clock_timestamp(),lease_token=NULL,lease_until=NULL
                        WHERE event_id=? AND lease_token=?
                        """, row.id(), row.lease());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return; // The next owner can recover after this lease expires.
            } catch (Exception failure) {
                long delay = 1L << Math.min(row.attempts(), 8);
                sql.update("""
                        UPDATE app.battle_outbox SET next_attempt_at=clock_timestamp()+make_interval(secs=>?),
                            lease_token=NULL,lease_until=NULL WHERE event_id=? AND lease_token=?
                        """, delay, row.id(), row.lease());
                LOG.warn("Battle outbox publication delayed");
            }
        }
    }

    private Optional<Claim> claim() {
        UUID lease = UUID.randomUUID();
        return sql.query("""
                UPDATE app.battle_outbox u SET lease_token=?,lease_until=clock_timestamp()+interval '30 seconds',
                    attempts=least(u.attempts+1,1000000)
                WHERE u.event_id=(SELECT event_id FROM app.battle_outbox
                    WHERE published_at IS NULL AND next_attempt_at<=clock_timestamp()
                      AND (lease_until IS NULL OR lease_until<clock_timestamp())
                    ORDER BY next_attempt_at,event_id LIMIT 1 FOR UPDATE SKIP LOCKED)
                RETURNING u.event_id,u.payload::text,u.attempts,u.correlation_id
                """, (row, ignored) -> new Claim(row.getObject(1, UUID.class), lease, row.getString(2), row.getInt(3),
                row.getObject(4, UUID.class)), lease)
                .stream().findFirst();
    }

    private void publish(Claim row) throws Exception {
        var properties = new MessageProperties();
        properties.setContentType("application/json");
        properties.setType(KEY);
        properties.setMessageId(row.id().toString());
        properties.setCorrelationId(row.correlation().toString());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        var confirm = new CorrelationData(row.lease().toString());
        broker.send("battle.events", KEY, new Message(row.payload().getBytes(StandardCharsets.UTF_8), properties), confirm);
        if (!confirm.getFuture().get(5, TimeUnit.SECONDS).isAck() || confirm.getReturned() != null)
            throw new IllegalStateException("Battle event was not confirmed and routed");
    }

    private record Claim(UUID id, UUID lease, String payload, int attempts, UUID correlation) {}
}
