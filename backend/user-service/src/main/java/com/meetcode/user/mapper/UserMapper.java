package com.meetcode.user.mapper;

import com.meetcode.user.domain.*;
import com.meetcode.user.dto.response.*;

public final class UserMapper {
    private UserMapper() {}
    public static PublicProfile publicProfile(User user) {
        return new PublicProfile(user.getId(), user.getUsername(), user.getDisplayName(),
                user.getRating(), user.getCreatedAt());
    }
    public static OwnProfile ownProfile(User user) {
        return new OwnProfile(user.getId(), user.getUsername(), user.getEmail(),
                user.getDisplayName(), user.getRating(), user.getRoles().stream()
                    .map(Role::getName).sorted().toList(), user.getCreatedAt(), user.getUpdatedAt());
    }
    public static LoginUser loginUser(User user) {
        return new LoginUser(user.getId(), user.getUsername(), user.getDisplayName(), user.getRating());
    }
    public static RatingHistoryResponse history(RatingHistory row) {
        return new RatingHistoryResponse(row.getId(), row.getBattleId(), row.getOldRating(),
                row.getNewRating(), row.getDelta(), row.getCreatedAt());
    }
}
