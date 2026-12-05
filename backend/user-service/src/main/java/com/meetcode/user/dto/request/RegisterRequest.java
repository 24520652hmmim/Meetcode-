package com.meetcode.user.dto.request;
import jakarta.validation.constraints.*;
public record RegisterRequest(
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Email @Size(max = 254) String email,
        @ValidPassword String password,
        @NotBlank @Size(max = 160) String displayName) {
    public RegisterRequest {
        if (username != null) username = username.strip().toLowerCase(java.util.Locale.ROOT);
        if (email != null) email = email.strip().toLowerCase(java.util.Locale.ROOT);
        if (displayName != null) displayName = displayName.strip();
    }
    @Override public String toString() { return "RegisterRequest[redacted]"; }
}
