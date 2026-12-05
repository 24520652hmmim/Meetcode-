package com.meetcode.user.dto.response;
import java.util.*;
import java.time.Instant;
public record OwnProfile(UUID id, String username, String email, String displayName, int rating, List<String> roles, Instant createdAt, Instant updatedAt) {}
