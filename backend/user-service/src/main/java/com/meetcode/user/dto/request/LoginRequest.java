package com.meetcode.user.dto.request;
import jakarta.validation.constraints.*;
public record LoginRequest(@NotBlank @Size(max = 254) String identifier,
                           @NotNull @Size(max = 256) String password) {
    @Override public String toString() { return "LoginRequest[redacted]"; }
}
