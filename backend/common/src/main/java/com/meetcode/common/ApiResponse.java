package com.meetcode.common;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ApiResponse<T>(
        boolean success,
        T data,
        ApiError error,
        UUID requestId,
        Instant timestamp) {

    public static <T> ApiResponse<T> ok(T data, UUID requestId) {
        return new ApiResponse<>(true, data, null, requestId, Instant.now());
    }

    public static ApiResponse<Void> failure(
            String code, String message, List<FieldError> details, UUID requestId) {
        return new ApiResponse<>(
                false, null, new ApiError(code, message, details), requestId, Instant.now());
    }
}
