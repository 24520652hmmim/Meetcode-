package com.meetcode.evaluation.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.integration.InternalJudgeClient;
import com.meetcode.evaluation.integration.WireJson;
import com.meetcode.evaluation.judge.Judge;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

public final class EvaluationProtocol {
    public static final String REQUEST_EXCHANGE = "submission.events";
    public static final String REQUEST_QUEUE = "evaluation.requested.v1";
    public static final String REQUESTED = "submission.requested.v1";
    public static final String RESULT_EXCHANGE = "evaluation.events";
    public static final String STARTED = "evaluation.started.v1";
    public static final String COMPLETED = "evaluation.completed.v1";
    public static final String QUARANTINE_EXCHANGE = "evaluation.quarantine";
    public static final String QUARANTINE_KEY = "evaluation.requested.failed.v1";

    private final ObjectMapper mapper;
    private final int maximumBytes;

    public EvaluationProtocol(ObjectMapper mapper, int maximumBytes) {
        this.mapper = WireJson.strict(mapper);
        this.maximumBytes = maximumBytes;
    }

    public Job decode(Message message) {
        var properties = message.getMessageProperties();
        if (message.getBody().length > maximumBytes
                || !REQUEST_EXCHANGE.equals(properties.getReceivedExchange())
                || !REQUESTED.equals(properties.getReceivedRoutingKey()) || !REQUESTED.equals(properties.getType())
                || !MessageProperties.CONTENT_TYPE_JSON.equals(properties.getContentType())
                || properties.getHeaders().keySet().stream().anyMatch(key -> key.startsWith("__Type"))) throw new Invalid();
        final Job job;
        try {
            job = mapper.readValue(message.getBody(), Job.class);
        } catch (IOException invalid) {
            throw new Invalid();
        }
        if (job == null || job.schemaVersion() != 1 || job.eventId() == null || job.correlationId() == null
                || job.submissionId() == null || job.attemptId() == null || job.submittedAt() == null || job.language() == null
                || !Judge.isCanonicalUuid(job.problemId()) || job.problemVersion() < 1
                || !job.eventId().toString().equals(properties.getMessageId())
                || !job.correlationId().toString().equals(properties.getCorrelationId())) throw new Invalid();
        return job;
    }

    public Message started(Job job, Instant now) {
        UUID id = eventId(job, STARTED);
        return encode(new Started(1, id, job.correlationId(), job.submissionId(), job.attemptId(), now), id, job, STARTED);
    }

    public Message completed(Job job, Result result, Instant now) {
        UUID id = eventId(job, COMPLETED);
        return encode(new Completed(1, id, job.correlationId(), job.submissionId(), job.attemptId(), result.verdict(),
                result.passed(), result.total(), result.runtimeMs(), result.memoryKb(), now, result.failureCode()),
                id, job, COMPLETED);
    }

    public Message quarantine(Message delivery, Job job, String reason) {
        byte[] original = delivery.getBody();
        String digest = InternalJudgeClient.sha256(original);
        UUID id = UUID.nameUUIDFromBytes((QUARANTINE_KEY + ":" + digest).getBytes(StandardCharsets.UTF_8));
        UUID correlation = job == null ? id : job.correlationId();
        return message(new Quarantine(1, reason, digest, original.length, job), id, correlation, QUARANTINE_KEY,
                maximumBytes);
    }

    private Message encode(Object event, UUID id, Job job, String type) {
        return message(event, id, job.correlationId(), type, maximumBytes);
    }

    private Message message(Object value, UUID id, UUID correlation, String type, int limit) {
        byte[] payload;
        try {
            payload = mapper.writeValueAsBytes(value);
        } catch (IOException failure) {
            throw new Invalid();
        }
        if (payload.length > limit) throw new Invalid();
        var properties = new MessageProperties();
        properties.setMessageId(id.toString());
        properties.setCorrelationId(correlation.toString());
        properties.setType(type);
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding(StandardCharsets.UTF_8.name());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        return new Message(payload, properties);
    }

    private static UUID eventId(Job job, String type) {
        String key = type + ":" + job.submissionId() + ":" + job.attemptId();
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    private record Started(int schemaVersion, UUID eventId, UUID correlationId, UUID submissionId, UUID attemptId,
                           Instant startedAt) {}
    private record Completed(int schemaVersion, UUID eventId, UUID correlationId, UUID submissionId, UUID attemptId,
                             Verdict verdict, Integer passedTestCases, Integer totalTestCases, Long executionTimeMs,
                             Long memoryUsedKb, Instant completedAt, FailureCode failureCode) {}
    private record Quarantine(int schemaVersion, String reason, String bodySha256, int bodyBytes, Job job) {}
    public static final class Invalid extends RuntimeException {
        public Invalid() { super("Invalid evaluation message"); }
    }
}
