package com.meetcode.battle.controller;

import com.meetcode.battle.config.BattleSettings;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.battle.service.BattleService;
import com.meetcode.common.ApiResponse;
import com.meetcode.common.BattleContract.Admission;
import com.meetcode.common.BattleContract.Check;
import com.meetcode.common.CorrelationIds;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@io.swagger.v3.oas.annotations.Hidden
public class BattleInternalController {
    private final BattleService battles;
    private final BattleSettings settings;

    public BattleInternalController(BattleService battles, BattleSettings settings) {
        this.battles = battles;
        this.settings = settings;
    }

    @PostMapping("/internal/v1/battles/{id}/admission")
    public ResponseEntity<ApiResponse<Admission>> admission(@PathVariable UUID id, @RequestBody Check check,
                                                            HttpServletRequest request) {
        settings.requireEnabled();
        if (check.userId() == null || check.problemId() == null || check.language() == null)
            throw new ApiException(400, "VALIDATION_ERROR", "Invalid battle submission identity");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(battles.admission(id, check),
                (UUID)request.getAttribute(CorrelationIds.HEADER)));
    }
}
