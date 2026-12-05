package com.meetcode.submission.controller;

import com.meetcode.common.*;
import com.meetcode.submission.dto.SubmissionDtos.ExecutionData;
import com.meetcode.submission.service.SubmissionReadService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@io.swagger.v3.oas.annotations.Hidden @RestController
public class ExecutionDataController {
    private final SubmissionReadService reads;
    public ExecutionDataController(SubmissionReadService reads) { this.reads=reads; }
    @GetMapping("/internal/v1/submissions/{id}/execution-data") @PreAuthorize("hasAuthority('SERVICE_evaluation')")
    public ResponseEntity<ApiResponse<ExecutionData>> execution(@PathVariable UUID id,@RequestParam UUID attemptId,HttpServletRequest request) {
        if(request.getParameterMap().size()!=1 || request.getParameterValues("attemptId").length!=1)
            throw new com.meetcode.submission.exception.ApiException(400,"VALIDATION_ERROR","Only one attemptId is accepted");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(reads.execution(id,attemptId),(UUID)request.getAttribute(CorrelationIds.HEADER)));
    }
}
