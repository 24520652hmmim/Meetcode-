package com.meetcode.battle.realtime;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@BattleRealtimeEnabled
class BattleSocketSessions {
    private record Connection(WebSocketSession socket, BattleSocketTickets.Player player, Set<String> subscriptions,
                              boolean connected) {}
    private final Map<String, Connection> connections = new HashMap<>();
    private final Clock clock;

    BattleSocketSessions(Clock clock) { this.clock = clock; }

    synchronized boolean open(WebSocketSession socket) {
        if (!(socket.getPrincipal() instanceof BattleSocketTickets.Player player)
                || !player.expiresAt().isAfter(clock.instant()) || connections.size() >= 512
                || connections.values().stream().filter(session -> session.player().id().equals(player.id())).count() >= 4) {
            return false;
        }
        connections.put(socket.getId(), new Connection(socket, player, new HashSet<>(), false));
        return true;
    }

    synchronized void closed(String session) { connections.remove(session); }

    synchronized void connect(String session) {
        var connection = connections.get(session);
        if (connection == null || connection.connected() || !connection.player().expiresAt().isAfter(clock.instant()))
            throw new AccessDeniedException("Battle socket access denied");
        connections.put(session, new Connection(connection.socket(), connection.player(), connection.subscriptions(), true));
    }

    synchronized boolean canDeliver(String session) {
        var connection = connections.get(session);
        return connection != null && connection.connected() && connection.player().expiresAt().isAfter(clock.instant());
    }

    synchronized void subscribe(String session, String id) {
        var connection = connections.get(session);
        if (!canDeliver(session) || id == null || id.isBlank() || id.length() > 64
                || connection.subscriptions().size() >= 16 || !connection.subscriptions().add(id))
            throw new AccessDeniedException("Subscription unavailable");
    }

    synchronized void unsubscribe(String session, String id) {
        var connection = connections.get(session);
        if (connection != null) connection.subscriptions().remove(id);
    }

    @Scheduled(fixedDelay = 1000)
    void expire() {
        List<WebSocketSession> expired;
        synchronized (this) {
            var now = clock.instant();
            expired = connections.values().stream().filter(connection -> !connection.player().expiresAt().isAfter(now))
                    .map(Connection::socket).toList();
        }
        for (var socket : expired) {
            try { socket.close(CloseStatus.POLICY_VIOLATION); }
            catch (IOException ignored) { closed(socket.getId()); }
        }
    }
}
