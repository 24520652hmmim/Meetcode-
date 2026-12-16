package com.meetcode.user.controller;

import com.meetcode.common.ApiResponse;
import com.meetcode.common.CorrelationIds;
import com.meetcode.common.PageResponse;
import com.meetcode.user.service.LeaderboardService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@ConditionalOnProperty(prefix = "meetcode.leaderboard", name = "enabled", havingValue = "true")
public class LeaderboardController {
    private final LeaderboardService leaderboard;

    public LeaderboardController(LeaderboardService leaderboard) { this.leaderboard = leaderboard; }

    @GetMapping("/api/v1/leaderboard")
    public ApiResponse<PageResponse<LeaderboardService.Entry>> page(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, HttpServletRequest request) {
        return ApiResponse.ok(leaderboard.page(page, size), (UUID) request.getAttribute(CorrelationIds.HEADER));
    }

    @GetMapping("/api/v1/users/me/ranking")
    public ApiResponse<LeaderboardService.Ranking> rank(@AuthenticationPrincipal Jwt principal, HttpServletRequest request) {
        return ApiResponse.ok(leaderboard.rank(UUID.fromString(principal.getSubject())),
                (UUID) request.getAttribute(CorrelationIds.HEADER));
    }
}
