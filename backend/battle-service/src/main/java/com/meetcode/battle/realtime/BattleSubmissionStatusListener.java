package com.meetcode.battle.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.integration.BattleClients;
import com.meetcode.battle.repository.BattleStore;
import com.meetcode.common.BattleSubmissionStatusHint;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@BattleRealtimeEnabled
public class BattleSubmissionStatusListener {
    private final ObjectMapper mapper;
    private final BattleClients submissions;
    private final BattleStore store;
    private final BattleRealtimeEvents events;

    BattleSubmissionStatusListener(ObjectMapper mapper, BattleClients submissions, BattleStore store, BattleRealtimeEvents events) {
        this.mapper = mapper;
        this.submissions = submissions;
        this.store = store;
        this.events = events;
    }

    @RabbitListener(queues = "battle.submission-status.v1", containerFactory = "battleListenerFactory")
    public void consume(Message message, Channel channel) throws IOException {
        var headers = message.getMessageProperties();
        String route = headers.getReceivedRoutingKey();
        if (message.getBody().length > 1024 || !"application/json".equals(headers.getContentType())
                || !"submission.events".equals(headers.getReceivedExchange()) || route == null
                || !BattleSubmissionStatusHint.ROUTES.contains(route) || !route.equals(headers.getType())) throw invalid();
        BattleSubmissionStatusHint hint;
        try { hint = mapper.readValue(message.getBody(), BattleSubmissionStatusHint.class); }
        catch (IOException failure) { throw invalid(); }
        if (hint == null || hint.schemaVersion() != 1 || hint.eventId() == null || hint.submissionId() == null
                || !hint.eventId().toString().equals(headers.getMessageId())) throw invalid();

        String correlation = com.meetcode.common.CorrelationIds.resolve(headers.getCorrelationId()).toString();
        try (var ignored = org.slf4j.MDC.putCloseable("requestId", correlation)) {
            var job = submissions.gradedJob(hint.submissionId());
            if (job != null) {
                if (!job.id().equals(hint.submissionId())) throw invalid();
                if (store.isParticipant(job.battleId(), job.userId())) events.submit(job);
            }
            channel.basicAck(headers.getDeliveryTag(), false);
        }
    }

    private static AmqpRejectAndDontRequeueException invalid() {
        return new AmqpRejectAndDontRequeueException("Invalid battle submission status reference", true, null);
    }
}
