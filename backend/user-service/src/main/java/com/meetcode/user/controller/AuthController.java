package com.meetcode.user.controller;

import com.meetcode.common.*;
import com.meetcode.user.dto.request.*;
import com.meetcode.user.dto.response.*;
import com.meetcode.user.exception.ApiException;
import com.meetcode.user.security.*;
import com.meetcode.user.service.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController @RequestMapping("/api/v1/auth")
public class AuthController {
    private final RegistrationService registration;
    private final AuthenticationService authentication;
    private final SessionService sessions;
    private final RefreshCookies cookies;
    private final AuthRateLimiter limiter;
    public AuthController(RegistrationService registration, AuthenticationService authentication,
            SessionService sessions, RefreshCookies cookies, AuthRateLimiter limiter) {
        this.registration = registration; this.authentication = authentication;
        this.sessions = sessions; this.cookies = cookies; this.limiter = limiter;
    }
    private UUID id(HttpServletRequest request) { return (UUID) request.getAttribute(CorrelationIds.HEADER); }

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Register a USER account", description = "Requires an allowlisted Origin; no automatic login.")
    @ApiResponse(responseCode = "201", description = "Account created")
    public ResponseEntity<com.meetcode.common.ApiResponse<PublicProfile>> register(
            @Valid @RequestBody RegisterRequest body, HttpServletRequest request) {
        limiter.account("register", IdentityRules.identifier(body.username()));
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore())
                .body(com.meetcode.common.ApiResponse.ok(registration.register(body), id(request)));
    }
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Login", description = "Returns an access JWT and HttpOnly refresh cookie; requires trusted Origin.")
    public ResponseEntity<com.meetcode.common.ApiResponse<TokenResponse>> login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return issued(authentication.login(body), request);
    }
    @PostMapping("/refresh")
    @Operation(summary = "Rotate the refresh cookie", description = "No body or access JWT required. Strict family replay policy; single-flight clients only.")
    public ResponseEntity<com.meetcode.common.ApiResponse<TokenResponse>> refresh(
            @CookieValue(name = RefreshCookies.NAME, required = false) String secret, HttpServletRequest request) {
        RefreshResult result = sessions.rotate(secret);
        if (!result.accepted()) {
            // Failure is mapped only after the transaction returned and replay revocation committed.
            throw new com.meetcode.user.exception.InvalidRefreshTokenException();
        }
        return issued(result.session(), request);
    }
    @PostMapping("/logout")
    @Operation(summary = "Revoke the current refresh family", description = "Idempotent. Access JWTs remain usable until expiry.")
    @ApiResponse(responseCode = "204", description = "Refresh family revoked and cookie cleared")
    public ResponseEntity<Void> logout(@CookieValue(name = RefreshCookies.NAME, required = false) String secret) {
        sessions.logout(secret);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }
    private ResponseEntity<com.meetcode.common.ApiResponse<TokenResponse>> issued(AuthSession session, HttpServletRequest request) {
        // Transactional service proxy has committed before tokens reach response headers or body.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookies.issue(session.refreshSecret(), session.deadline()).toString())
                .body(com.meetcode.common.ApiResponse.ok(session.response(), id(request)));
    }
}
