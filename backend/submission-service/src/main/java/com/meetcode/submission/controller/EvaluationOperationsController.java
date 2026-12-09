package com.meetcode.submission.controller;

import com.meetcode.submission.service.EvaluationRecovery;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@Profile({"local", "test"})
@io.swagger.v3.oas.annotations.Hidden
public class EvaluationOperationsController {
    private final EvaluationRecovery recovery;

    public EvaluationOperationsController(EvaluationRecovery recovery) {
        this.recovery = recovery;
    }

    @PostMapping("/ops/v1/evaluation/{submissionId}/attempts/{attemptId}/replay")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> replay(@PathVariable UUID submissionId, @PathVariable UUID attemptId,
                                       @AuthenticationPrincipal Jwt operator) {
        recovery.replay(submissionId, attemptId, UUID.fromString(operator.getSubject()));
        return ResponseEntity.accepted().build();
    }
}
