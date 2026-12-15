package com.meetcode.battle.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.common.BattleContract.Job;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

@Configuration(proxyBeanMethods = false)
@BattleRealtimeEnabled
public class BattleRealtimeEvents {
    private static final String STARTED = "meetcode:battle:realtime:started:v1";
    private static final String STATUS = "meetcode:battle:realtime:submission-status:v1";
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(BattleRealtimeEvents.class);

    record SubmissionStatus(int schemaVersion, String type, UUID battleId, UUID submissionId, String status) {}
    record OwnerStatus(UUID owner, SubmissionStatus event) {}

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;

    BattleRealtimeEvents(StringRedisTemplate redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    @TransactionalEventListener
    public void started(BattleStarted event) {
        try { publish(STARTED, event); }
        catch (ApiException unavailable) { LOG.warn("Battle start notification could not be sent"); }
    }

    void submit(Job canonical) {
        var event = new SubmissionStatus(1, "battle.submission.status.v1", canonical.battleId(), canonical.id(), canonical.status());
        publish(STATUS, new OwnerStatus(canonical.userId(), event));
    }

    private void publish(String channel, Object payload) {
        try { redis.convertAndSend(channel, mapper.writeValueAsString(payload)); }
        catch (DataAccessException | JsonProcessingException unavailable) {
            throw new ApiException(503, "BATTLE_REALTIME_UNAVAILABLE", "Battle notifications unavailable");
        }
    }

    @Bean RedisMessageListenerContainer battleRealtimeRedis(RedisConnectionFactory connection,
                                                           SimpMessagingTemplate sockets) {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connection);
        container.addMessageListener((message, pattern) -> {
            try {
                var event = mapper.readValue(message.getBody(), BattleStarted.class);
                sockets.convertAndSend(BattleSocketRouting.ROOM_PREFIX + event.battleId(), event);
                for (UUID participant : event.participantIds())
                    sockets.convertAndSendToUser(participant.toString(), BattleSocketRouting.START_QUEUE, event);
            } catch (Exception failure) { LOG.warn("Battle start notification could not be delivered"); }
        }, new ChannelTopic(STARTED));
        container.addMessageListener((message, pattern) -> {
            try {
                var delivery = mapper.readValue(message.getBody(), OwnerStatus.class);
                sockets.convertAndSendToUser(delivery.owner().toString(), BattleSocketRouting.SUBMISSION_QUEUE, delivery.event());
            } catch (Exception failure) { LOG.warn("Battle submission notification could not be delivered"); }
        }, new ChannelTopic(STATUS));
        return container;
    }
}
