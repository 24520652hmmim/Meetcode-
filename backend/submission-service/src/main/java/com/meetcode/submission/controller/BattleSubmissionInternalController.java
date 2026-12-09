package com.meetcode.submission.controller;

import com.meetcode.common.ApiResponse;
import com.meetcode.common.BattleContract.Job;
import com.meetcode.common.BattleContract.Snapshot;
import com.meetcode.common.CorrelationIds;
import com.meetcode.submission.service.BattleSubmissionLedger;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@io.swagger.v3.oas.annotations.Hidden
@RestController
@RequestMapping("/internal/v1/battle-submissions")
public class BattleSubmissionInternalController {
    private final BattleSubmissionLedger ledger;
    public BattleSubmissionInternalController(BattleSubmissionLedger ledger) { this.ledger = ledger; }

    @GetMapping("/{submission}")
    public ResponseEntity<ApiResponse<Job>> job(@PathVariable UUID submission, HttpServletRequest request) {
        return ledger.job(submission).map(job -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(job, requestId(request)))).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/battles/{battle}")
    public ResponseEntity<ApiResponse<Snapshot>> snapshot(@PathVariable UUID battle, @RequestParam Instant deadline,
                                                           HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok(ledger.snapshot(battle, deadline), requestId(request)));
    }

    private UUID requestId(HttpServletRequest request) { return (UUID)request.getAttribute(CorrelationIds.HEADER); }
}
