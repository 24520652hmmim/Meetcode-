package com.meetcode.user.service;

import com.meetcode.user.domain.*;
import com.meetcode.user.dto.response.*;
import com.meetcode.user.exception.ApiException;
import com.meetcode.user.mapper.UserMapper;
import com.meetcode.user.repository.UserRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
public class ProfileService {
    private final UserRepository users;
    private final Clock clock;
    public ProfileService(UserRepository users, Clock clock) { this.users = users; this.clock = clock; }
    private User own(UUID id) {
        return users.findWithRoles(id).filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(404, "USER_NOT_FOUND", "User not found"));
    }
    @Transactional(readOnly = true)
    public OwnProfile ownProfile(UUID id) { return UserMapper.ownProfile(own(id)); }
    @Transactional
    public OwnProfile patch(UUID id, String displayName) {
        User user = own(id);
        user.renameDisplay(IdentityRules.displayName(displayName), clock.instant());
        users.flush();
        return UserMapper.ownProfile(user);
    }
    @Transactional(readOnly = true)
    public PublicProfile publicProfile(UUID id) {
        return users.findByIdAndStatus(id, UserStatus.ACTIVE).map(UserMapper::publicProfile)
                .orElseThrow(() -> new ApiException(404, "USER_NOT_FOUND", "User not found"));
    }
}
