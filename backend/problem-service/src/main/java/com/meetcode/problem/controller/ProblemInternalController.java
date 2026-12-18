package com.meetcode.problem.controller;

import com.meetcode.common.ApiResponse;
import com.meetcode.problem.dto.request.ProblemRequests.Candidates;
import com.meetcode.problem.dto.response.ProblemResponses.*;
import com.meetcode.problem.service.*;
import java.util.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Hidden;

@Hidden @RestController @RequestMapping("/internal/v1/problems")
public class ProblemInternalController {
    private final ProblemQueryService queries;
    public ProblemInternalController(ProblemQueryService queries) { this.queries=queries; }
    @GetMapping("/{id}/submission-metadata") @PreAuthorize("hasAuthority('SERVICE_submission')")
    public ApiResponse<SubmissionMetadata> submission(@PathVariable UUID id,HttpServletRequest request) {
        return ApiResponse.ok(queries.submission(id.toString()),ProblemPublicController.requestId(request));
    }
    @GetMapping("/{id}/evaluation-data") @PreAuthorize("hasAuthority('SERVICE_evaluation')")
    public ApiResponse<EvaluationData> evaluation(@PathVariable UUID id,@RequestParam long version,HttpServletRequest request) {
        ProblemPublicController.parameters(request,Set.of("version"));
        if(version<1) throw ProblemRules.error(400,"VALIDATION_ERROR","Positive pinned version required");
        return ApiResponse.ok(queries.evaluation(id.toString(),version),ProblemPublicController.requestId(request));
    }
    @GetMapping("/{id}/preview-data") @PreAuthorize("hasAuthority('SERVICE_evaluation')")
    public ApiResponse<EvaluationData> preview(@PathVariable UUID id,@RequestParam long version,HttpServletRequest request) {
        ProblemPublicController.parameters(request,Set.of("version"));
        if(version<1) throw ProblemRules.error(400,"VALIDATION_ERROR","Positive pinned version required");
        return ApiResponse.ok(queries.preview(id.toString(),version),ProblemPublicController.requestId(request));
    }
    @GetMapping("/{id}/versions/{version}/test-cases/{caseId}/{kind}") @PreAuthorize("hasAuthority('SERVICE_evaluation')")
    public ResponseEntity<byte[]> artifact(@PathVariable UUID id,@PathVariable long version,@PathVariable UUID caseId,@PathVariable String kind) {
        byte[] bytes=queries.artifact(id.toString(),version,caseId.toString(),kind);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Content-SHA256",com.meetcode.problem.storage.ArtifactStorage.checksum(bytes)).contentLength(bytes.length).body(bytes);
    }
    @PostMapping("/recommendation-candidates") @PreAuthorize("hasAuthority('SERVICE_recommendation')")
    public ApiResponse<CandidatePage> candidates(@Valid @RequestBody Candidates body,HttpServletRequest request) {
        return ApiResponse.ok(queries.candidates(body),ProblemPublicController.requestId(request));
    }
    public record CandidateIds(@jakarta.validation.constraints.NotEmpty @jakarta.validation.constraints.Size(max=50)
                               List<@jakarta.validation.constraints.NotNull UUID> problemIds) {}

    @PostMapping("/recommendation-candidates/validate") @PreAuthorize("hasAuthority('SERVICE_recommendation')")
    public ApiResponse<List<Candidate>> validateCandidates(@Valid @RequestBody CandidateIds body, HttpServletRequest request) {
        return ApiResponse.ok(queries.validateCandidates(body.problemIds()), ProblemPublicController.requestId(request));
    }
}
