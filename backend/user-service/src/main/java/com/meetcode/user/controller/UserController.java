package com.meetcode.user.controller;

import com.meetcode.common.*;
import com.meetcode.user.dto.request.ProfilePatchRequest;
import com.meetcode.user.dto.response.*;
import com.meetcode.user.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController @RequestMapping("/api/v1/users")
@SecurityRequirement(name = "bearerAuth")
public class UserController {
    private final ProfileService profiles;
    private final RatingReadService ratings;
    public UserController(ProfileService profiles, RatingReadService ratings) { this.profiles = profiles; this.ratings = ratings; }
    private UUID requestId(HttpServletRequest request) { return (UUID) request.getAttribute(CorrelationIds.HEADER); }
    @GetMapping("/me") @Operation(summary = "Read own private profile")
    public ApiResponse<OwnProfile> me(@AuthenticationPrincipal Jwt principal, HttpServletRequest request) {
        return ApiResponse.ok(profiles.ownProfile(UUID.fromString(principal.getSubject())), requestId(request));
    }
    @PatchMapping("/me") @Operation(summary = "Update own display name only")
    public ApiResponse<OwnProfile> patch(@AuthenticationPrincipal Jwt principal,
            @Valid @RequestBody ProfilePatchRequest body, HttpServletRequest request) {
        return ApiResponse.ok(profiles.patch(UUID.fromString(principal.getSubject()), body.displayName()), requestId(request));
    }
    @GetMapping("/{userId}") @Operation(summary = "Read an active user's public-facing profile")
    public ApiResponse<PublicProfile> profile(@PathVariable UUID userId, HttpServletRequest request) {
        return ApiResponse.ok(profiles.publicProfile(userId), requestId(request));
    }
    @GetMapping("/{userId}/rating-history") @Operation(summary = "Read rating history", description = "Zero-based page, size 1..100; createdAt DESC, id DESC. No sort override.")
    public ApiResponse<PageResponse<RatingHistoryResponse>> history(@PathVariable UUID userId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return ApiResponse.ok(ratings.history(userId, page, size), requestId(request));
    }
}
