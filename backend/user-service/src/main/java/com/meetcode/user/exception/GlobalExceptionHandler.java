package com.meetcode.user.exception;

import com.meetcode.common.ApiResponse;
import com.meetcode.common.CorrelationIds;
import com.meetcode.common.FieldError;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final com.meetcode.user.security.RefreshCookies refreshCookies;
    public GlobalExceptionHandler(com.meetcode.user.security.RefreshCookies refreshCookies) {
        this.refreshCookies = refreshCookies;
    }
    @ExceptionHandler(InvalidRefreshTokenException.class)
    ResponseEntity<Object> invalidRefresh(HttpServletRequest request) {
        return ResponseEntity.status(401).header("Cache-Control", "no-store")
                .header("Set-Cookie", refreshCookies.clear().toString())
                .body(ApiResponse.failure("INVALID_REFRESH_TOKEN", "Invalid refresh token", List.of(), requestId(request)));
    }


    private UUID requestId(HttpServletRequest request) {
        Object value = request.getAttribute(CorrelationIds.HEADER);
        return value instanceof UUID id ? id : CorrelationIds.resolve(null);
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Object> handleApiException(ApiException exception, HttpServletRequest request) {
        return ResponseEntity.status(exception.status()).body(ApiResponse.failure(
                exception.code(), exception.getMessage(), List.of(), requestId(request)));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    ResponseEntity<Object> integrity(Exception exception, HttpServletRequest request) {
        return ResponseEntity.status(409).body(ApiResponse.failure("USER_ALREADY_EXISTS",
                "Account could not be created with these details", List.of(), requestId(request)));
    }

    @ExceptionHandler({org.springframework.orm.ObjectOptimisticLockingFailureException.class,
            org.springframework.dao.PessimisticLockingFailureException.class})
    ResponseEntity<Object> concurrentChange(Exception exception, HttpServletRequest request) {
        return ResponseEntity.status(409).body(ApiResponse.failure("CONFLICT",
                "Concurrent change; retry the request", List.of(), requestId(request)));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    ResponseEntity<Object> forbidden(Exception exception, HttpServletRequest request) {
        return ResponseEntity.status(403).body(ApiResponse.failure("ACCESS_DENIED",
                "Access denied", List.of(), requestId(request)));
    }

    @ExceptionHandler(com.meetcode.user.security.AuthRateLimiter.RateLimited.class)
    ResponseEntity<Object> rateLimited(com.meetcode.user.security.AuthRateLimiter.RateLimited exception,
            HttpServletRequest request) {
        return ResponseEntity.status(429).header("Retry-After", Long.toString(exception.retryAfter()))
                .body(ApiResponse.failure("RATE_LIMITED", "Too many requests", List.of(), requestId(request)));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception exception, HttpServletRequest request) {
        UUID id = requestId(request);
        LOG.error("request_failed requestId={} type={}", id, exception.getClass().getSimpleName());
        return ResponseEntity.status(500).body(ApiResponse.failure(
                "INTERNAL_ERROR", "An unexpected error occurred", List.of(), id));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest webRequest) {
        var request = ((ServletWebRequest) webRequest).getRequest();
        String code = switch (status.value()) {
            case 400 -> "VALIDATION_ERROR";
            case 401 -> "UNAUTHENTICATED";
            case 403 -> "FORBIDDEN";
            case 404 -> "NOT_FOUND";
            case 405 -> "METHOD_NOT_ALLOWED";
            case 409 -> "CONFLICT";
            case 429 -> "RATE_LIMITED";
            default -> status.is5xxServerError() ? "INTERNAL_ERROR" : "REQUEST_ERROR";
        };
        List<FieldError> details = exception instanceof MethodArgumentNotValidException validation
                ? validation.getBindingResult().getFieldErrors().stream()
                    .map(error -> new FieldError(error.getField(), "Invalid value"))
                    .toList()
                : List.of();
        return new ResponseEntity<>(ApiResponse.failure(
                code, HttpStatus.valueOf(status.value()).getReasonPhrase(), details,
                requestId(request)), headers, status);
    }
}
