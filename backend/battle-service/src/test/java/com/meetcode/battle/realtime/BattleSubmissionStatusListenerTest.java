package com.meetcode.battle.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.battle.integration.BattleClients;
import com.meetcode.battle.repository.BattleStore;
import com.meetcode.common.BattleContract.Job;
import com.meetcode.common.BattleSubmissionStatusHint;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BattleSubmissionStatusListenerTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final BattleClients submissions = mock(BattleClients.class);
    private final BattleStore store = mock(BattleStore.class);
    private final BattleRealtimeEvents events = mock(BattleRealtimeEvents.class);
    private final Channel channel = mock(Channel.class);
    private final BattleSubmissionStatusListener listener = new BattleSubmissionStatusListener(mapper, submissions, store, events);

    @Test void aDelayedPendingHintUsesTheCurrentCommittedStatus() throws Exception {
        UUID submission = UUID.randomUUID();
        var canonical = new Job(submission, UUID.randomUUID(), UUID.randomUUID(), "problem", 1,
                "ACCEPTED", Instant.now(), 80L, 1024L);
        when(submissions.gradedJob(submission)).thenReturn(canonical);
        when(store.isParticipant(canonical.battleId(), canonical.userId())).thenReturn(true);

        listener.consume(pendingHint(submission), channel);

        var order = inOrder(events, channel);
        order.verify(events).submit(canonical);
        order.verify(channel).basicAck(7, false);
    }

    @Test void doesNotRelayAnUnrelatedSubmission() throws Exception {
        listener.consume(pendingHint(UUID.randomUUID()), channel);
        verifyNoInteractions(events);
    }

    private Message pendingHint(UUID submission) throws Exception {
        UUID event = UUID.randomUUID();
        var properties = new MessageProperties();
        properties.setContentType("application/json");
        properties.setReceivedExchange("submission.events");
        properties.setReceivedRoutingKey(BattleSubmissionStatusHint.PENDING);
        properties.setType(BattleSubmissionStatusHint.PENDING);
        properties.setMessageId(event.toString());
        properties.setDeliveryTag(7);
        return new Message(mapper.writeValueAsBytes(new BattleSubmissionStatusHint(1, event, submission)), properties);
    }
}
