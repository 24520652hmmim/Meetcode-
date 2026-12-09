package com.meetcode.gateway.config;

public final class BattleRoutePolicy {
    private static final String ID = "[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}";
    private BattleRoutePolicy() {}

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
