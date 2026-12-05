package com.meetcode.submission.integration.messaging;

import com.meetcode.submission.service.EvaluationResultService;
import com.rabbitmq.client.Channel;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.*;
import static org.mockito.Mockito.*;

class EvaluationConsumerTest {
    @Test void ackIsAfterTransactionalServiceReturnsAndMalformedMessageIsRejected() throws Exception {
        var protocol=mock(EvaluationProtocol.class);var service=mock(EvaluationResultService.class);var channel=mock(Channel.class);
        var properties=new MessageProperties();properties.setDeliveryTag(17L);var message=new Message(new byte[0],properties);
        var delivery=new EvaluationProtocol.Delivery(Events.STARTED,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),null,"synthetic");
        when(protocol.decode(message)).thenReturn(delivery);when(service.apply(delivery)).thenReturn(EvaluationResultService.Outcome.STARTED);
        var consumer=new EvaluationConsumer(protocol,service,new SimpleMeterRegistry());consumer.receive(message,channel);
        var order=inOrder(service,channel);order.verify(service).apply(delivery);order.verify(channel).basicAck(17L,false);
        reset(channel);when(protocol.decode(message)).thenThrow(new EvaluationProtocol.Invalid());consumer.receive(message,channel);
        verify(channel).basicReject(17L,false);verify(channel,never()).basicAck(anyLong(),anyBoolean());
    }
}
