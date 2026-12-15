package com.meetcode.battle.realtime;

import com.meetcode.battle.repository.BattleStore;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
@BattleRealtimeEnabled
class BattleSocketRouting implements ChannelInterceptor {
    static final String SUBMISSION_QUEUE = "/queue/battle.submission-status";
    static final String START_QUEUE = "/queue/battle.start";
    static final String ROOM_PREFIX = "/topic/battles/";
    private static final Pattern ROOM = Pattern.compile(ROOM_PREFIX + "([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})");
    private final BattleStore store;
    private final BattleSocketSessions sessions;
    private final Clock clock;

    BattleSocketRouting(BattleStore store, BattleSocketSessions sessions, Clock clock) {
        this.store = store;
        this.sessions = sessions;
        this.clock = clock;
    }

    @Override public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var headers = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (headers == null) throw denied();
        if (headers.getCommand() == StompCommand.DISCONNECT) return message;
        if (headers.isHeartbeat()) {
            if (!sessions.canDeliver(headers.getSessionId())) throw denied();
            return message;
        }
        if (!(headers.getUser() instanceof BattleSocketTickets.Player player)
                || !player.expiresAt().isAfter(clock.instant()) || headers.getCommand() == null) throw denied();

        switch (headers.getCommand()) {
            case CONNECT, STOMP -> sessions.connect(headers.getSessionId());
            case SUBSCRIBE -> {
                if (!"auto".equals(headers.getAck()) && headers.getAck() != null) throw denied();
                authorize(player.id(), headers.getDestination());
                sessions.subscribe(headers.getSessionId(), headers.getSubscriptionId());
            }
            case UNSUBSCRIBE -> sessions.unsubscribe(headers.getSessionId(), headers.getSubscriptionId());
            default -> throw denied();
        }
        return message;
    }

    void authorize(UUID user, String destination) {
        if (("/user" + SUBMISSION_QUEUE).equals(destination) || ("/user" + START_QUEUE).equals(destination)) return;
        if (destination != null) {
            var room = ROOM.matcher(destination);
            if (room.matches() && store.isParticipant(UUID.fromString(room.group(1)), user)) return;
        }
        throw denied();
    }

    private static AccessDeniedException denied() { return new AccessDeniedException("Battle socket access denied"); }
}
