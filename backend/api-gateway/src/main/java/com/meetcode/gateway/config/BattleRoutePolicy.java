package com.meetcode.gateway.config;

import org.springframework.http.HttpHeaders;

public final class BattleRoutePolicy {
    public static final String SOCKET = "/ws/battles";
    public static final String SOCKET_TICKET = "/api/v1/battles/websocket-ticket";
    private static final String ID = "[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}";
    private BattleRoutePolicy() {}

    static boolean socketProtocols(HttpHeaders headers) {
        var protocols = headers.getValuesAsList("Sec-WebSocket-Protocol");
        return protocols.size() == 2 && "v12.stomp".equals(protocols.getFirst())
                && protocols.get(1).matches("meetcode-ticket\\.[A-Za-z0-9_.-]{80}");
    }

    public static boolean owns(String method, String path) {
        return switch (method) {
            case "GET" -> path.equals("/api/v1/battles") || path.matches("/api/v1/battles/" + ID)
                    || path.equals("/api/v1/matchmaking");
            case "POST" -> path.equals("/api/v1/battles/rooms") || path.equals("/api/v1/battles/rooms/join")
                    || path.matches("/api/v1/battles/" + ID + "/cancel") || path.equals("/api/v1/matchmaking");
            case "DELETE" -> path.equals("/api/v1/matchmaking");
            default -> false;
        };
    }
}
