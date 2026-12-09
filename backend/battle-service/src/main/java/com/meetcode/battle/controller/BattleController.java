package com.meetcode.battle.controller;

import com.meetcode.battle.config.BattleSettings;
import com.meetcode.battle.domain.Battles.*;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.battle.integration.BattleClients;
import com.meetcode.battle.service.BattleService;
import com.meetcode.battle.service.BattleService.QueueView;
import com.meetcode.common.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@io.swagger.v3.oas.annotations.security.SecurityRequirement(name = "bearerAuth")
public class BattleController {
    private final BattleSettings settings;
    private final BattleClients clients;
    private final BattleService battles;

    public BattleController(BattleSettings settings, BattleClients clients, BattleService battles) {
        this.settings = settings;
        this.clients = clients;
        this.battles = battles;
    }

    public record CreateRoom(@NotNull Language language) {}
    public record JoinRoom(@NotNull @Pattern(regexp = "[A-Za-z0-9_-]{32}") String invitation) {
        @Override public String toString() { return "JoinRoom[invitation redacted]"; }
    }

    @PostMapping("/api/v1/battles/rooms")
    public ResponseEntity<ApiResponse<PrivateRoom>> room(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRoom body,
                                                           HttpServletRequest request) {
        settings.requireEnabled();
        var view = battles.createRoom(user(jwt), body.language(), clients.select(body.language()));
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(ApiResponse.ok(view, requestId(request)));
    }

    @PostMapping("/api/v1/battles/rooms/join")
    public ApiResponse<View> join(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody JoinRoom body,
                                  HttpServletRequest request) {
        settings.requireEnabled();
        return ApiResponse.ok(battles.join(user(jwt), body.invitation()), requestId(request));
    }

    @GetMapping("/api/v1/battles")
    public ApiResponse<PageResponse<View>> history(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        settings.requireEnabled();
        if (page < 0 || page > 100000 || size < 1 || size > 100)
            throw new ApiException(400, "VALIDATION_ERROR", "Invalid page or size");
        return ApiResponse.ok(battles.history(user(jwt), page, size), requestId(request));
    }

    @GetMapping("/api/v1/battles/{id}")
    public ApiResponse<View> detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, HttpServletRequest request) {
        settings.requireEnabled();
        return ApiResponse.ok(battles.detail(user(jwt), id), requestId(request));
    }

    @PostMapping("/api/v1/battles/{id}/cancel")
    public ApiResponse<View> cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, HttpServletRequest request) {
        settings.requireEnabled();
        return ApiResponse.ok(battles.cancel(user(jwt), id), requestId(request));
    }

    @PostMapping("/api/v1/matchmaking")
    public ApiResponse<QueueView> enqueue(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRoom body,
                                             HttpServletRequest request) {
        settings.requireEnabled();
        UUID user = user(jwt);
        int rating = clients.rating(user, jwt.getTokenValue());
        return ApiResponse.ok(new QueueView(battles.enqueue(user, rating, body.language()), null), requestId(request));
    }

    @GetMapping("/api/v1/matchmaking")
    public ApiResponse<QueueView> queue(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        settings.requireEnabled();
        return ApiResponse.ok(battles.queueView(user(jwt)), requestId(request));
    }

    @DeleteMapping("/api/v1/matchmaking")
    public ApiResponse<QueueView> leaveQueue(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        settings.requireEnabled();
        return ApiResponse.ok(new QueueView(battles.cancelQueue(user(jwt)), null), requestId(request));
    }

    private UUID user(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    private UUID requestId(HttpServletRequest request) { return (UUID)request.getAttribute(CorrelationIds.HEADER); }
}
