package com.meetcode.submission.controller;

import com.meetcode.common.*;
import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.dto.SubmissionDtos.*;
import com.meetcode.submission.service.*;
import com.meetcode.submission.exception.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController @SecurityRequirement(name="bearerAuth")
public class SubmissionController {
    private final SubmissionService submissions;private final SubmissionReadService reads;
    public SubmissionController(SubmissionService submissions,SubmissionReadService reads) { this.submissions=submissions;this.reads=reads; }
    private UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    private UUID requestId(HttpServletRequest request) { return (UUID)request.getAttribute(CorrelationIds.HEADER); }
    private static void parameters(HttpServletRequest request,Set<String> allowed) {
        request.getParameterMap().forEach((key,values) -> { if(!allowed.contains(key) || values.length!=1) throw new ApiException(400,"VALIDATION_ERROR","Unsupported or repeated query parameter"); });
    }
    @PostMapping(value="/api/v1/submissions",consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<Accepted>> create(@AuthenticationPrincipal Jwt principal,@Valid @RequestBody Create body,
            @RequestHeader(name="Idempotency-Key",required=false) String key,HttpServletRequest request) {
        parameters(request,Set.of());
        var result=submissions.create(user(principal),body,key,requestId(request));
        return ResponseEntity.accepted().location(URI.create("/api/v1/submissions/"+result.submissionId())).cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(result,requestId(request)));
    }
    @GetMapping("/api/v1/submissions/{id}")
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id,@AuthenticationPrincipal Jwt principal,
            @RequestParam(defaultValue="false") boolean includeSource,HttpServletRequest request) {
        parameters(request,Set.of("includeSource"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(reads.detail(user(principal),id,includeSource),requestId(request)));
    }
    @GetMapping("/api/v1/users/me/submissions")
    public ResponseEntity<ApiResponse<PageResponse<History>>> history(@AuthenticationPrincipal Jwt principal,
            @RequestParam(required=false) String problemId,@RequestParam(required=false) Language language,@RequestParam(required=false) Status status,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,HttpServletRequest request) {
        parameters(request,Set.of("problemId","language","status","page","size"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(reads.history(user(principal),problemId,language,status,page,size),requestId(request)));
    }
    @GetMapping("/api/v1/problems/{problemId}/submissions")
    public ResponseEntity<ApiResponse<PageResponse<History>>> problemHistory(@PathVariable String problemId,@AuthenticationPrincipal Jwt principal,
            @RequestParam(required=false) Language language,@RequestParam(required=false) Status status,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,HttpServletRequest request) {
        parameters(request,Set.of("language","status","page","size"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(reads.history(user(principal),problemId,language,status,page,size),requestId(request)));
    }
}
