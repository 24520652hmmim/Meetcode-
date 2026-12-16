package com.meetcode.user.controller;

import com.meetcode.common.ApiResponse;
import com.meetcode.common.CorrelationIds;
import com.meetcode.user.domain.UserStatus;
import com.meetcode.user.exception.ApiException;
import com.meetcode.user.repository.UserRepository;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@Hidden
@RestController
public class RatingInternalController {
    public record Rating(UUID id, int rating) {}

    private final UserRepository users;
    public RatingInternalController(UserRepository users) { this.users = users; }

    @GetMapping("/internal/v1/users/{id}/rating")
    public ResponseEntity<ApiResponse<Rating>> rating(@PathVariable UUID id, HttpServletRequest request) {
        var user = users.findByIdAndStatus(id, UserStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(404, "USER_NOT_FOUND", "User not found"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(
                new Rating(id, user.getRating()), (UUID) request.getAttribute(CorrelationIds.HEADER)));
    }
}
