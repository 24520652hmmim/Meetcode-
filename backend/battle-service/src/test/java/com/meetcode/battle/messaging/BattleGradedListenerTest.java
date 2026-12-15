package com.meetcode.battle.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.integration.BattleClients;
import com.meetcode.battle.service.BattleService;
import com.meetcode.common.BattleContract.Job;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class BattleGradedListenerTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final BattleClients submissions = mock(BattleClients.class);
    private final BattleService battles = mock(BattleService.class);
    private final Channel channel = mock(Channel.class);
    private final BattleGradedListener listener = new BattleGradedListener(mapper, submissions, battles);

    @Test void verifiesCanonicalGradeAndCommitsBeforeAck() throws Exception {
        UUID event = UUID.randomUUID(), submission = UUID.randomUUID(), user = UUID.randomUUID();
        Job job = new Job(submission, UUID.randomUUID(), user, "p", 3, "ACCEPTED", Instant.now(), 80L, 2000L);
        when(submissions.gradedJob(submission)).thenReturn(job);
        listener.consume(message(event, submission, user), channel);
        var order = inOrder(battles, channel);
        order.verify(battles).graded(eq(event), matches("[a-f0-9]{64}"), eq(job));
        order.verify(channel).basicAck(7, false);
    }

    @Test void mismatchedVerdictOrParticipantIsRejectedWithoutAck() throws Exception {
        UUID submission = UUID.randomUUID();
        when(submissions.gradedJob(submission)).thenReturn(new Job(submission, UUID.randomUUID(), UUID.randomUUID(),
                "p", 3, "WRONG_ANSWER", Instant.now(), null, null));
        assertThatThrownBy(() -> listener.consume(message(UUID.randomUUID(), submission, UUID.randomUUID()), channel))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(battles, channel);
    }

    private Message message(UUID event, UUID submission, UUID user) throws Exception {
        var properties = new MessageProperties();
        properties.setContentType("application/json");
        properties.setReceivedExchange("submission.events");
        properties.setReceivedRoutingKey("submission.graded.v1");
        properties.setType("submission.graded.v1");
        properties.setMessageId(event.toString());
        properties.setDeliveryTag(7);
        return new Message(mapper.writeValueAsBytes(Map.of("schemaVersion", 1, "eventId", event, "submissionId",
                submission, "userId", user, "problemId", "p", "problemVersion", 3, "verdict", "ACCEPTED")), properties);
    }
}
