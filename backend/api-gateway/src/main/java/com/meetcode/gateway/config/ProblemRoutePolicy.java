package com.meetcode.gateway.config;

public final class ProblemRoutePolicy {
    private static final String ID="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final String BASE="/api/v1/problems/"+ID;
    private ProblemRoutePolicy() {}
    public static boolean publicRead(String method,String path) {
        return "GET".equals(method) && (path.equals("/api/v1/problems") || path.equals("/api/v1/skills")
                || path.matches(BASE) || path.matches(BASE+"/examples") || path.matches(BASE+"/templates/(PYTHON|CPP|JAVA)"));
    }
    public static boolean admin(String method,String path) {
        return switch(method) {
            case "GET" -> path.equals("/api/v1/admin/problems") || path.matches("/api/v1/admin/problems/"+ID) || path.equals("/api/v1/admin/skills");
            case "POST" -> path.equals("/api/v1/problems") || path.matches(BASE+"/(publish|test-cases)") || path.equals("/api/v1/admin/skills");
            case "PATCH" -> path.matches(BASE) || path.matches("/api/v1/admin/skills/[a-z0-9]+(?:-[a-z0-9]+)*");
            case "DELETE" -> path.matches(BASE) || path.matches(BASE+"/test-cases/"+ID) || path.matches("/api/v1/admin/skills/[a-z0-9]+(?:-[a-z0-9]+)*");
            default -> false;
        };
    }
    public static boolean owns(String method,String path) { return publicRead(method,path)||admin(method,path); }
}
