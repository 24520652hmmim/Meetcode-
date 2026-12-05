package com.meetcode.user.security;

import com.meetcode.security.mvc.SecurityResponses;
import com.meetcode.user.config.AuthSettings;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

public class AuthMutationFilter extends OncePerRequestFilter {
    private static final Set<String> PATHS = Set.of("/api/v1/auth/register", "/api/v1/auth/login",
            "/api/v1/auth/refresh", "/api/v1/auth/logout");
    private final AuthSettings settings;
    private final AuthRateLimiter limiter;
    private final SecurityResponses errors;
    public AuthMutationFilter(AuthSettings settings, AuthRateLimiter limiter, SecurityResponses errors) {
        this.settings = settings; this.limiter = limiter; this.errors = errors;
    }
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String path = request.getRequestURI();
        String suppliedOrigin = request.getHeader("Origin");
        if (path.startsWith("/api/v1/") && suppliedOrigin != null && !settings.allowedOrigins().contains(suppliedOrigin)) {
            errors.write(request, response, 403, "ACCESS_DENIED", "Untrusted request origin"); return;
        }
        if (!"POST".equals(request.getMethod()) || !PATHS.contains(path)) {
            chain.doFilter(request, response); return;
        }
        response.setHeader("Cache-Control", "no-store");
        String origin = request.getHeader("Origin");
        if (origin == null || !settings.allowedOrigins().contains(origin)) {
            errors.write(request, response, 403, "ACCESS_DENIED", "Untrusted request origin"); return;
        }
        if (path.endsWith("/login") || path.endsWith("/register")) {
            try {
                if (request.getContentType() == null || !MediaType.APPLICATION_JSON
                        .isCompatibleWith(MediaType.parseMediaType(request.getContentType()))) {
                    errors.write(request, response, 415, "UNSUPPORTED_MEDIA_TYPE", "JSON content type required"); return;
                }
            } catch (IllegalArgumentException invalid) {
                errors.write(request, response, 415, "UNSUPPORTED_MEDIA_TYPE", "JSON content type required"); return;
            }
        } else if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            errors.write(request, response, 400, "VALIDATION_ERROR", "Request body is not accepted"); return;
        }
        try {
            // No X-Forwarded-For trust. Behind Gateway this is a conservative shared gateway-IP limit.
            if (!path.endsWith("/logout")) limiter.ip(path, request.getRemoteAddr());
        } catch (AuthRateLimiter.RateLimited limited) {
            response.setHeader("Retry-After", Long.toString(limited.retryAfter()));
            errors.write(request, response, 429, "RATE_LIMITED", "Too many requests"); return;
        }
        chain.doFilter(request, response);
    }
}
