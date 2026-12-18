package com.meetcode.problem.controller;

import com.meetcode.common.*;
import com.meetcode.problem.domain.ProblemModels.Visibility;
import com.meetcode.problem.dto.request.ProblemRequests.*;
import com.meetcode.problem.dto.response.ProblemResponses.*;
import com.meetcode.problem.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController @PreAuthorize("hasRole('ADMIN')") @SecurityRequirement(name="bearerAuth")
public class ProblemAdminController {
    private final ProblemAuthoringService authoring;
    private final ProblemPublishingService publishing;
    private final TaxonomyService taxonomy;
    public ProblemAdminController(ProblemAuthoringService authoring,ProblemPublishingService publishing,TaxonomyService taxonomy) {
        this.authoring=authoring; this.publishing=publishing; this.taxonomy=taxonomy;
    }
    @PostMapping("/api/v1/problems")
    public ResponseEntity<ApiResponse<AdminProblem>> create(@Valid @RequestBody Create body,HttpServletRequest request) {
        return ResponseEntity.status(201).body(ApiResponse.ok(authoring.create(body),ProblemPublicController.requestId(request)));
    }
    @PatchMapping("/api/v1/problems/{id}")
    public ApiResponse<AdminProblem> patch(@PathVariable UUID id,@RequestHeader(name="If-Match",required=false) String revision,
            @Valid @RequestBody Patch body,HttpServletRequest request) {
        return ApiResponse.ok(authoring.patch(id.toString(),ProblemRules.revision(revision),body),ProblemPublicController.requestId(request));
    }
    @DeleteMapping("/api/v1/problems/{id}")
    public ResponseEntity<Void> archive(@PathVariable UUID id,@RequestHeader(name="If-Match",required=false) String revision) {
        authoring.archive(id.toString(),ProblemRules.revision(revision)); return ResponseEntity.noContent().build();
    }
    @GetMapping("/api/v1/admin/problems")
    public ApiResponse<PageResponse<AdminProblem>> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,HttpServletRequest request) {
        ProblemPublicController.parameters(request,Set.of("page","size"));
        return ApiResponse.ok(authoring.list(page,size),ProblemPublicController.requestId(request));
    }
    @GetMapping("/api/v1/admin/problems/{id}")
    public ApiResponse<AdminProblem> detail(@PathVariable UUID id,HttpServletRequest request) {
        return ApiResponse.ok(authoring.detail(id.toString()),ProblemPublicController.requestId(request));
    }
    @PostMapping("/api/v1/problems/{id}/publish")
    public ApiResponse<Published> publish(@PathVariable UUID id,@RequestHeader(name="If-Match",required=false) String revision,HttpServletRequest request) {
        if(request.getContentLengthLong()>0 || request.getHeader("Transfer-Encoding")!=null)
            throw ProblemRules.error(400,"VALIDATION_ERROR","Publish accepts only an If-Match header and no body");
        return ApiResponse.ok(publishing.publish(id.toString(),ProblemRules.revision(revision)),ProblemPublicController.requestId(request));
    }
    @PostMapping(value="/api/v1/problems/{id}/test-cases",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<AttachedCase>> attach(@PathVariable UUID id,@RequestHeader(name="If-Match",required=false) String revision,
            @RequestParam Visibility visibility,@RequestPart MultipartFile inputFile,@RequestPart MultipartFile expectedOutputFile,
            @RequestParam(required=false) String explanation,HttpServletRequest request) throws Exception {
        Set<String> names=new HashSet<>();
        for(var part:request.getParts()) if(!names.add(part.getName()) || !Set.of("visibility","inputFile","expectedOutputFile","explanation").contains(part.getName()))
            throw ProblemRules.error(400,"VALIDATION_ERROR","Unsupported upload part");
        return ResponseEntity.status(201).body(ApiResponse.ok(authoring.attach(id.toString(),ProblemRules.revision(revision),visibility,inputFile,expectedOutputFile,explanation),ProblemPublicController.requestId(request)));
    }
    @DeleteMapping("/api/v1/problems/{id}/test-cases/{caseId}")
    public ResponseEntity<Void> detach(@PathVariable UUID id,@PathVariable UUID caseId,@RequestHeader(name="If-Match",required=false) String revision) {
        authoring.detach(id.toString(),caseId.toString(),ProblemRules.revision(revision)); return ResponseEntity.noContent().build();
    }
    @GetMapping("/api/v1/admin/skills")
    public ApiResponse<List<Skill>> skills(HttpServletRequest request) { return ApiResponse.ok(taxonomy.list(true),ProblemPublicController.requestId(request)); }
    @PostMapping("/api/v1/admin/skills")
    public ResponseEntity<ApiResponse<Skill>> createSkill(@Valid @RequestBody CreateSkill body,HttpServletRequest request) {
        return ResponseEntity.status(201).body(ApiResponse.ok(taxonomy.create(body),ProblemPublicController.requestId(request)));
    }
    @PatchMapping("/api/v1/admin/skills/{id}")
    public ApiResponse<Skill> patchSkill(@PathVariable String id,@Valid @RequestBody PatchSkill body,HttpServletRequest request) {
        return ApiResponse.ok(taxonomy.patch(id,body),ProblemPublicController.requestId(request));
    }
    @DeleteMapping("/api/v1/admin/skills/{id}")
    public ResponseEntity<Void> deactivate(@PathVariable String id) { taxonomy.deactivate(id); return ResponseEntity.noContent().build(); }
}
