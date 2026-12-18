package com.meetcode.gateway.config;

import java.util.Set;

public final class UserRoutePolicy {
    private static final String UUID = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final Set<String> AUTH = Set.of("/api/v1/auth/register", "/api/v1/auth/login",
            "/api/v1/auth/refresh", "/api/v1/auth/logout");
    private UserRoutePolicy() {}
    public static boolean authMutation(String method, String path) {
        return "POST".equals(method) && AUTH.contains(path);
    }
    public static boolean protectedUser(String method, String path) {
        if ("/api/v1/users/me".equals(path)) return "GET".equals(method) || "PATCH".equals(method);
        return "GET".equals(method) && (path.equals("/api/v1/leaderboard") || path.equals("/api/v1/users/me/ranking")
                || path.matches("/api/v1/users/" + UUID)
                || path.matches("/api/v1/users/" + UUID + "/rating-history"));
    }
    public static boolean owns(String method, String path) {
        return authMutation(method, path) || protectedUser(method, path);
    }
}
