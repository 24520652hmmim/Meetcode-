package com.meetcode.gateway.config;

public final class RecommendationRoutePolicy {
    private static final String BASE = "/api/v1/users/me/recommendations";
    private static final String ID = "[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}";

    private RecommendationRoutePolicy() {}

    public static boolean owns(String method, String path) {
        return switch (method) {
            case "GET" -> path.equals("/api/v1/users/me/skills") || path.equals(BASE) || path.matches(BASE + "/runs/" + ID);
            case "POST" -> path.equals(BASE + "/refresh") || path.equals(BASE + "/feedback");
            default -> false;
        };
    }
}
