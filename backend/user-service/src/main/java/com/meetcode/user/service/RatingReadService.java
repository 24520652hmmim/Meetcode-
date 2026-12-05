package com.meetcode.user.service;

import com.meetcode.common.PageResponse;
import com.meetcode.user.domain.UserStatus;
import com.meetcode.user.dto.response.RatingHistoryResponse;
import com.meetcode.user.exception.ApiException;
import com.meetcode.user.mapper.UserMapper;
import com.meetcode.user.repository.*;
import java.util.UUID;
import org.springframework.data.domain.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
public class RatingReadService {
    private final UserRepository users;
    private final RatingHistoryRepository histories;
    public RatingReadService(UserRepository users, RatingHistoryRepository histories) {
        this.users = users; this.histories = histories;
    }
    @Transactional(readOnly = true)
    public PageResponse<RatingHistoryResponse> history(UUID userId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(400, "VALIDATION_ERROR", "Invalid pagination bounds");
        }
        if (users.findByIdAndStatus(userId, UserStatus.ACTIVE).isEmpty()) {
            throw new ApiException(404, "USER_NOT_FOUND", "User not found");
        }
        var result = histories.findByUserId(userId, PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return PageResponse.of(result.getContent().stream().map(UserMapper::history).toList(),
                page, size, result.getTotalElements());
    }
}
