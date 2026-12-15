package com.meetcode.recommendation.service;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.recommendation.domain.Recommendations.Graded;
import com.rabbitmq.client.Channel;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HashSet;
import java.util.HexFormat;

import static com.meetcode.recommendation.domain.Recommendations.SKILL_ID;

@Component
@ConditionalOnProperty(prefix = "meetcode.recommendation", name = "enabled", havingValue = "true")
public class GradedListener {
    private static final String KEY = "submission.graded.v1";
    private final ObjectMapper mapper;
    private final SkillEvidence evidence;
    private final Clock clock;
    private final MeterRegistry meters;

    public GradedListener(ObjectMapper mapper, SkillEvidence evidence, Clock clock, MeterRegistry meters) {
        this.mapper = mapper;
        this.evidence = evidence;
        this.clock = clock;
        this.meters = meters;
    }

    @RabbitListener(id = "recommendation-graded", queues = "recommendation.graded.v1", containerFactory = "recommendationListenerFactory",
            autoStartup = "${RECOMMENDATION_CONSUMER_ENABLED:true}")
    public void consume(Message message, Channel channel) throws Exception {
        var props = message.getMessageProperties();
        if (message.getBody().length > 8192 || !"application/json".equals(props.getContentType())
                || !"submission.events".equals(props.getReceivedExchange()) || !KEY.equals(props.getReceivedRoutingKey())
                || !KEY.equals(props.getType())) throw invalid();
        Graded supplied;
        try {
            supplied = mapper.readerFor(Graded.class).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .readValue(message.getBody());
        } catch (IOException failure) { throw invalid(); }
        if (supplied == null || supplied.schemaVersion() != 1 || supplied.eventId() == null || supplied.submissionId() == null
                || supplied.userId() == null || supplied.problemId() == null || supplied.problemVersion() < 1
                || supplied.verdict() == null || supplied.difficulty() == null || supplied.submittedAt() == null
                || supplied.gradedAt() == null || supplied.gradedAt().isBefore(supplied.submittedAt())
                || supplied.gradedAt().isAfter(clock.instant().plusSeconds(300)) || supplied.skillIds() == null
                || supplied.skillIds().isEmpty() || supplied.skillIds().size() > 10
                || !supplied.eventId().toString().equals(props.getMessageId())
                || supplied.skillIds().stream().anyMatch(id -> id == null || id.length() > 100 || !id.matches(SKILL_ID))
                || new HashSet<>(supplied.skillIds()).size() != supplied.skillIds().size()) throw invalid();
        var semantic = new Graded(1, null, supplied.submissionId(), supplied.userId(), supplied.problemId(), supplied.problemVersion(),
                supplied.verdict(), supplied.difficulty(), supplied.skillIds().stream().sorted().toList(), supplied.submittedAt(), supplied.gradedAt());
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(semantic)));
        boolean inserted = evidence.record(supplied, hash);
        meters.counter("meetcode.recommendation.grade", "outcome", inserted ? "applied" : "duplicate").increment();
        if (inserted) meters.timer("meetcode.recommendation.projection.lag")
                .record(java.time.Duration.between(supplied.gradedAt(), clock.instant()).abs());
        channel.basicAck(props.getDeliveryTag(), false);
    }

    private static AmqpRejectAndDontRequeueException invalid() {
        return new AmqpRejectAndDontRequeueException("Invalid canonical graded event", true, null);
    }
}
