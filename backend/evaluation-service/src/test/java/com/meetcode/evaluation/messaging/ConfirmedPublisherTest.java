package com.meetcode.evaluation.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ConfirmedPublisherTest {
    @Test void rejectsNacksAndRetriesTheSameMessage() throws InterruptedException {
        var template = mock(RabbitTemplate.class);
        var message = new Message(new byte[]{1}, new MessageProperties());
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(3);
            data.getFuture().complete(new CorrelationData.Confirm(false, "synthetic"));
            return null;
        }).when(template).send(eq("exchange"), eq("key"), same(message), any(CorrelationData.class));
        try (var publisher = new ConfirmedPublisher(template, 1, 500)) {
            assertThat(publisher.send("exchange", "key", message)).isFalse();
        }
        verify(template, times(3)).send(eq("exchange"), eq("key"), same(message), any(CorrelationData.class));
    }

    @Test void mandatoryReturnOverridesPositiveConfirm() throws InterruptedException {
        var template = mock(RabbitTemplate.class);
        var message = new Message(new byte[]{1}, new MessageProperties());
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(3);
            data.setReturned(new ReturnedMessage(message, 312, "NO_ROUTE", "exchange", "key"));
            data.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(template).send(anyString(), anyString(), same(message), any(CorrelationData.class));
        try (var publisher = new ConfirmedPublisher(template, 1, 500)) {
            assertThat(publisher.send("exchange", "key", message)).isFalse();
        }
    }

    @Test void missingConfirmTimesOut() throws InterruptedException {
        var template = mock(RabbitTemplate.class);
        try (var publisher = new ConfirmedPublisher(template, 1, 100)) {
            assertThat(publisher.send("exchange", "key", new Message(new byte[]{1}, new MessageProperties()))).isFalse();
        }
    }
}
