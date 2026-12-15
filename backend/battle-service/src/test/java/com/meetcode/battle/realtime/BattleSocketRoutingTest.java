package com.meetcode.battle.realtime;

import com.meetcode.battle.repository.BattleStore;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BattleSocketRoutingTest {
    private final Instant now = Instant.parse("2026-12-15T01:00:00Z");
    private final UUID user = UUID.randomUUID();
    private final BattleStore store = mock(BattleStore.class);
    private final BattleSocketSessions sessions = mock(BattleSocketSessions.class);
    private final MessageChannel channel = mock(MessageChannel.class);
    private final BattleSocketRouting routing = new BattleSocketRouting(store, sessions, Clock.fixed(now, ZoneOffset.UTC));

    @Test void onlyParticipantsCanSubscribeToAnExactRoomDestination() {
        UUID battle = UUID.randomUUID();
        String destination = "/topic/battles/" + battle;
        assertThatThrownBy(() -> routing.preSend(frame(StompCommand.SUBSCRIBE, destination, now.plusSeconds(60)), channel))
                .isInstanceOf(AccessDeniedException.class);
        when(store.isParticipant(battle, user)).thenReturn(true);
        routing.preSend(frame(StompCommand.SUBSCRIBE, destination, now.plusSeconds(60)), channel);
        verify(sessions).subscribe("socket", "sub");
        assertThatThrownBy(() -> routing.authorize(user, "/topic/battles/**")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> routing.authorize(user, "/queue/battle.submission-status-userother"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test void rejectsClientPublishingAndExpiredSessions() {
        assertThatThrownBy(() -> routing.preSend(frame(StompCommand.SEND, "/topic/battles/" + UUID.randomUUID(),
                now.plusSeconds(60)), channel)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> routing.preSend(frame(StompCommand.SUBSCRIBE, "/user/queue/battle.start", now), channel))
                .isInstanceOf(AccessDeniedException.class);
    }

    private Message<byte[]> frame(StompCommand command, String destination, Instant expiry) {
        var headers = StompHeaderAccessor.create(command);
        headers.setUser(new BattleSocketTickets.Player(user, expiry));
        headers.setSessionId("socket");
        headers.setSubscriptionId("sub");
        headers.setDestination(destination);
        return MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
    }
}
