package com.meetcode.gateway.config;
public final class SubmissionRoutePolicy {
    private static final String UUID="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private SubmissionRoutePolicy() {}
    public static boolean owns(String method,String path) {
        return "POST".equals(method) && path.equals("/api/v1/submissions") || "GET".equals(method)
                && (path.matches("/api/v1/submissions/"+UUID) || path.equals("/api/v1/users/me/submissions")
                    || path.matches("/api/v1/problems/[^/]{1,256}/submissions"));
    }
}
