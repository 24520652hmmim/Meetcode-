package com.meetcode.submission.integration.messaging;

import com.meetcode.common.BattleSubmissionStatusHint;
import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.outbox.OutboxRepository.Claim;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class ConfirmedPublisher {
    private final RabbitTemplate rabbit;private final SubmissionSettings settings;
    public ConfirmedPublisher(RabbitTemplate rabbit,SubmissionSettings settings) { this.rabbit=rabbit;this.settings=settings; }
    public void send(Claim row) throws Exception {
        if(!row.type().equals(row.routingKey()) || (!java.util.Set.of(Events.REQUESTED,Events.GRADED).contains(row.type())
                && !BattleSubmissionStatusHint.ROUTES.contains(row.type()))) throw new IllegalStateException("Invalid outbox contract");
        byte[] bytes=row.payload().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>settings.maxEventBytes()) throw new IllegalStateException("Event exceeds configured size");
        var properties=new MessageProperties();properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);properties.setContentEncoding("UTF-8");
        properties.setMessageId(row.eventId().toString());properties.setCorrelationId(row.correlationId().toString());properties.setType(row.type());
        var correlation=new CorrelationData(row.eventId()+":"+row.leaseToken());
        rabbit.send(Events.SUBMISSION_EXCHANGE,row.routingKey(),new Message(bytes,properties),correlation);
        var confirm=correlation.getFuture().get(settings.confirmTimeoutMs(),TimeUnit.MILLISECONDS);
        // Spring AMQP populates returned message before completing correlated confirms.
        if(!confirm.isAck() || correlation.getReturned()!=null) throw new IllegalStateException("Message was not confirmed and routed");
    }
}
