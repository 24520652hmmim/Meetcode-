package com.meetcode.user.service;

import com.meetcode.user.dto.response.TokenResponse;
import java.time.Instant;

// Internal transaction result. Controllers expose only the access response and an HttpOnly cookie.
public record AuthSession(TokenResponse response, String refreshSecret, Instant deadline) {
    @Override public String toString() { return "AuthSession[redacted]"; }
}
