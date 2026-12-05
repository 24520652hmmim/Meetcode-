package com.meetcode.user.dto.request;
import jakarta.validation.constraints.*;
public record ProfilePatchRequest(@NotBlank @Size(max = 160) String displayName) {
    public ProfilePatchRequest { if (displayName != null) displayName = displayName.strip(); }
}

