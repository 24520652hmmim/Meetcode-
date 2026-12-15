package com.meetcode.recommendation.controller;

import com.meetcode.common.ApiResponse;
import com.meetcode.common.CorrelationIds;
import com.meetcode.recommendation.domain.Recommendations.*;
import com.meetcode.recommendation.exception.ApiException;
import com.meetcode.recommendation.service.CandidateClient;
import com.meetcode.recommendation.service.RecommendationReads;
import com.meetcode.recommendation.service.RecommendationRuns;
import com.meetcode.recommendation.service.SkillProfiles;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

import static com.meetcode.recommendation.domain.Recommendations.SKILL_ID;

@RestController
@RequestMapping("/api/v1/users/me")
@SecurityRequirement(name = "bearerAuth")
@ConditionalOnProperty(prefix = "meetcode.recommendation", name = "enabled", havingValue = "true")
public class RecommendationsController {
    public record Refresh(@Size(max = 5) List<@NotNull @Size(max = 100) @Pattern(regexp = SKILL_ID) String> skillIds,
                          Difficulty difficulty) {}
    public record Feedback(@NotNull UUID eventId, @NotNull UUID runId, @NotNull UUID problemId, @NotNull Action type) {}

    private final SkillProfiles profiles;
    private final CandidateClient catalog;
    private final RecommendationRuns runs;
    private final RecommendationReads reads;

    public RecommendationsController(SkillProfiles profiles, CandidateClient catalog, RecommendationRuns runs, RecommendationReads reads) {
        this.profiles = profiles;
        this.catalog = catalog;
        this.runs = runs;
        this.reads = reads;
    }

    @GetMapping("/skills")
    public ResponseEntity<ApiResponse<SkillProfile>> skills(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ok(profiles.get(user(jwt), catalog.taxonomy()), request));
    }

    @GetMapping("/recommendations")
    public ResponseEntity<ApiResponse<Snapshot>> recommendations(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "10") int limit, HttpServletRequest request) {
        if (limit < 1 || limit > 10) throw new ApiException(400, "VALIDATION_ERROR", "Limit must be between 1 and 10");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ok(reads.snapshot(user(jwt), limit), request));
    }

    @PostMapping("/recommendations/refresh")
    public ResponseEntity<ApiResponse<RunStatus>> refresh(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody(required = false) Refresh refresh, HttpServletRequest request) {
        List<String> goals = refresh == null || refresh.skillIds() == null ? List.of() : refresh.skillIds().stream().distinct().sorted().toList();
        if (!goals.isEmpty()) {
            var available = catalog.taxonomy().stream().map(Tag::id).toList();
            if (!available.containsAll(goals)) throw new ApiException(400, "VALIDATION_ERROR", "Choose active skill IDs");
        }
        var run = runs.request(user(jwt), goals, refresh == null ? null : refresh.difficulty());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(ok(runs.view(run), request));
    }

    @GetMapping("/recommendations/runs/{id}")
    public ResponseEntity<ApiResponse<RunStatus>> run(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, HttpServletRequest request) {
        var run = runs.own(user(jwt), id).orElseThrow(() -> new ApiException(404, "RECOMMENDATION_NOT_FOUND", "Recommendation run not found"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ok(runs.view(run), request));
    }

    @PostMapping("/recommendations/feedback")
    public ResponseEntity<Void> feedback(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Feedback feedback) {
        runs.feedback(user(jwt), feedback.eventId(), feedback.runId(), feedback.problemId(), feedback.type());
        return ResponseEntity.noContent().build();
    }

    private static UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    private static <T> ApiResponse<T> ok(T data, HttpServletRequest request) {
        return ApiResponse.ok(data, (UUID) request.getAttribute(CorrelationIds.HEADER));
    }
}
