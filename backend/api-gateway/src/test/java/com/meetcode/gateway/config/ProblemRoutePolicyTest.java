package com.meetcode.gateway.config;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class ProblemRoutePolicyTest {
    @Test void exactOwnershipNeverCapturesSubmissionInternalOrUserSkills() {
        String id=UUID.randomUUID().toString();
        assertThat(ProblemRoutePolicy.publicRead("GET","/api/v1/problems/"+id)).isTrue();
        assertThat(ProblemRoutePolicy.admin("POST","/api/v1/problems/"+id+"/publish")).isTrue();
        for(String path:java.util.List.of("/api/v1/problems/"+id+"/submissions","/internal/v1/problems/"+id+"/evaluation-data",
                "/actuator/health","/api/v1/users/me/skills","/v3/api-docs")) assertThat(ProblemRoutePolicy.owns("GET",path)).isFalse();
    }
}
