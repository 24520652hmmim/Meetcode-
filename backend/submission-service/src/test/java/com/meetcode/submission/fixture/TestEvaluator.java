package com.meetcode.submission.fixture;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.submission.integration.messaging.Events.*;
import com.meetcode.submission.integration.messaging.Events;
import com.meetcode.submission.domain.SubmissionTypes.Status;
import com.rabbitmq.client.*;
import java.time.Instant;
import java.util.*;

public final class TestEvaluator {
    private final ObjectMapper mapper;
    public TestEvaluator(ObjectMapper mapper) { this.mapper=mapper; }
    public boolean processOne(Channel channel) throws Exception {
        GetResponse response=channel.basicGet("evaluation.requested.v1",false);
        if(response==null) return false;
        Requested request=mapper.readValue(response.getBody(),Requested.class);
        Completed result=new Completed(1,UUID.randomUUID(),request.correlationId(),request.submissionId(),request.attemptId(),Status.ACCEPTED,1,1,1L,1024L,Instant.now(),null,List.of());
        channel.confirmSelect();
        channel.basicPublish(Events.EVALUATION_EXCHANGE,Events.COMPLETED,true,new AMQP.BasicProperties.Builder()
                .contentType("application/json").deliveryMode(2).messageId(result.eventId().toString())
                .correlationId(result.correlationId().toString()).type(Events.COMPLETED).build(),mapper.writeValueAsBytes(result));
        channel.waitForConfirmsOrDie(5000);channel.basicAck(response.getEnvelope().getDeliveryTag(),false);return true;
    }
}
