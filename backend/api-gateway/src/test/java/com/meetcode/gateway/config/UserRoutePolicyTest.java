package com.meetcode.gateway.config;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class UserRoutePolicyTest {
    @Test void exactImplementedRoutesOnly() {
        assertThat(UserRoutePolicy.owns("POST", "/api/v1/auth/login")).isTrue();
        assertThat(UserRoutePolicy.owns("GET", "/api/v1/auth/login")).isFalse();
        assertThat(UserRoutePolicy.owns("PATCH", "/api/v1/users/me")).isTrue();
        assertThat(UserRoutePolicy.owns("GET", "/api/v1/users/" + UUID.randomUUID())).isTrue();
        assertThat(UserRoutePolicy.owns("GET", "/api/v1/leaderboard")).isTrue();
        assertThat(UserRoutePolicy.owns("GET", "/api/v1/users/me/ranking")).isTrue();
        for (String path : java.util.List.of("/api/v1/users/me/submissions", "/api/v1/users/me/battles",
                "/api/v1/users/me/skills", "/api/v1/users/me/recommendations", "/api/v1/problems/1/submissions",
                "/internal/users", "/internal/v1/users/" + UUID.randomUUID() + "/rating", "/actuator/env")) {
            assertThat(UserRoutePolicy.owns("GET", path)).isFalse();
        }
    }
}
