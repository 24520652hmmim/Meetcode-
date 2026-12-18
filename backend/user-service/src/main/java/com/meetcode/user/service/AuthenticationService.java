package com.meetcode.user.service;

import com.meetcode.user.domain.UserStatus;
import com.meetcode.user.dto.request.LoginRequest;
import com.meetcode.user.exception.ApiException;
import com.meetcode.user.repository.UserRepository;
import com.meetcode.user.security.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final SessionService sessions;
    private final AuthRateLimiter limiter;
    private final String dummyHash;
    public AuthenticationService(UserRepository users, PasswordEncoder passwords,
                                 SessionService sessions, AuthRateLimiter limiter) {
        this.users = users; this.passwords = passwords; this.sessions = sessions; this.limiter = limiter;
        // Computed once at startup, never per unknown-account request.
        this.dummyHash = passwords.encode(java.util.UUID.randomUUID().toString());
    }
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED, timeout = 10)
    public AuthSession login(LoginRequest request) {
        String canonical = IdentityRules.identifier(request.identifier());
        limiter.account("login", canonical);
        var found = users.findForLogin(canonical);
        boolean validLength = PasswordPolicy.valid(request.password());
        // Always run a BCrypt comparison; never send oversized input to BCrypt.
        String candidate = validLength ? request.password() : "invalid-dummy-password";
        boolean matches = passwords.matches(candidate,
                found.map(user -> user.getPasswordHash()).orElse(dummyHash));
        if (!validLength || !matches || found.isEmpty() || found.get().getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(401, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        return sessions.start(found.get());
    }
}
