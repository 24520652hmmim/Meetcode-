package com.meetcode.user.service;

import com.meetcode.user.domain.User;
import com.meetcode.user.dto.request.RegisterRequest;
import com.meetcode.user.dto.response.PublicProfile;
import com.meetcode.user.exception.ApiException;
import com.meetcode.user.mapper.UserMapper;
import com.meetcode.user.repository.*;
import java.time.Clock;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwords;
    private final Clock clock;
    public RegistrationService(UserRepository users, RoleRepository roles, PasswordEncoder passwords, Clock clock) {
        this.users = users; this.roles = roles; this.passwords = passwords; this.clock = clock;
    }
    @Transactional
    public PublicProfile register(RegisterRequest request) {
        String username = IdentityRules.username(request.username());
        String email = IdentityRules.identifier(request.email());
        if (!com.meetcode.user.security.PasswordPolicy.valid(request.password())) {
            throw new ApiException(400, "VALIDATION_ERROR", "Invalid password length");
        }
        if (users.existsByUsernameOrEmail(username, email)) {
            throw new ApiException(409, "USER_ALREADY_EXISTS", "Account could not be created with these details");
        }
        var role = roles.findByName("USER").orElseThrow(() -> new IllegalStateException("Role seed missing"));
        var user = User.register(username, email, passwords.encode(request.password()),
                IdentityRules.displayName(request.displayName()), role, clock.instant());
        // Flush inside the transaction so concurrent canonical duplicates hit DB uniqueness.
        users.saveAndFlush(user);
        return UserMapper.publicProfile(user);
    }
}
