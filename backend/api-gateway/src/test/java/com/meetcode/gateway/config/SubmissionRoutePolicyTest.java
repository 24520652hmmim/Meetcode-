package com.meetcode.gateway.config;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class SubmissionRoutePolicyTest {
    @Test void ownershipOverridesOnlyReservedSubmissionChildren() {
        String problem=UUID.randomUUID().toString();
        assertThat(SubmissionRoutePolicy.owns("GET","/api/v1/users/me/submissions")).isTrue();
        assertThat(UserRoutePolicy.owns("GET","/api/v1/users/me/submissions")).isFalse();
        assertThat(SubmissionRoutePolicy.owns("GET","/api/v1/problems/"+problem+"/submissions")).isTrue();
        assertThat(ProblemRoutePolicy.owns("GET","/api/v1/problems/"+problem+"/submissions")).isFalse();
        for(String path:java.util.List.of("/internal/v1/submissions/"+UUID.randomUUID()+"/execution-data","/api/v1/users/me/skills","/api/v1/users/me/recommendations","/actuator/env")) assertThat(SubmissionRoutePolicy.owns("GET",path)).isFalse();
    }
}
