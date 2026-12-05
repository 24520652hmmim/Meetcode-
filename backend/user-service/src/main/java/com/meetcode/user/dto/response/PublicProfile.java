package com.meetcode.user.dto.response;
import java.util.*;
import java.time.Instant;
public record PublicProfile(UUID id, String username, String displayName, int rating, Instant createdAt) {}
