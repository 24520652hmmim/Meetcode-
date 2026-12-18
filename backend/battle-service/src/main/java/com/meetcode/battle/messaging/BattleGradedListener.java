package com.meetcode.battle.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.battle.integration.BattleClients;
import com.meetcode.battle.service.BattleService;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

@Component
public class BattleGradedListener {
    private static final String KEY = "submission.graded.v1";
    private final ObjectMapper mapper;
    private final BattleClients submissions;
    private final BattleService battles;

    public BattleGradedListener(ObjectMapper mapper, BattleClients submissions, BattleService battles) {
        this.mapper = mapper;
        this.submissions = submissions;
        this.battles = battles;
    }

    @RabbitListener(queues = "battle.graded.v1", containerFactory = "battleListenerFactory",
            autoStartup = "${meetcode.battle.enabled:false}")
    public void consume(Message message, Channel channel) throws Exception {
        JsonNode event;
        UUID eventId;
        UUID submissionId;
        UUID userId;
        var properties = message.getMessageProperties();
        if (message.getBody().length > 262144 || !"application/json".equals(properties.getContentType())
                || !"submission.events".equals(properties.getReceivedExchange())
                || !KEY.equals(properties.getReceivedRoutingKey()) || !KEY.equals(properties.getType())) throw invalid();
        try {
            event = mapper.reader().with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readTree(message.getBody());
            if (!event.path("schemaVersion").isInt() || event.path("schemaVersion").intValue() != 1) throw invalid();
            eventId = UUID.fromString(event.path("eventId").asText());
            submissionId = UUID.fromString(event.path("submissionId").asText());
            userId = UUID.fromString(event.path("userId").asText());
            if (!eventId.toString().equals(properties.getMessageId()) || !event.path("problemId").isTextual()
                    || !event.path("problemVersion").isIntegralNumber() || event.path("problemVersion").longValue() < 1
                    || !event.path("verdict").isTextual()) throw invalid();
        } catch (IOException | IllegalArgumentException malformed) {
            throw invalid();
        }
        String correlation = com.meetcode.common.CorrelationIds.resolve(properties.getCorrelationId()).toString();
        try (var ignored = org.slf4j.MDC.putCloseable("requestId", correlation)) {
            var job = submissions.gradedJob(submissionId);
            if (job != null) {
                if (!submissionId.equals(job.id()) || !userId.equals(job.userId())
                        || !event.path("problemId").asText().equals(job.problemId())
                        || event.path("problemVersion").longValue() != job.problemVersion()
                        || !event.path("verdict").asText().equals(job.status())) throw invalid();
                String fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(message.getBody()));
                try { battles.graded(eventId, fingerprint, job); }
                catch (ApiException failure) { if (failure.status() == 409) throw invalid(); else throw failure; }
            }
            channel.basicAck(properties.getDeliveryTag(), false);
        }
    }

    private AmqpRejectAndDontRequeueException invalid() {
        return new AmqpRejectAndDontRequeueException("Invalid canonical graded event", true, null);
    }
}
