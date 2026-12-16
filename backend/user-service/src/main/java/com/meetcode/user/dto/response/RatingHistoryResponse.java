package com.meetcode.user.dto.response;
import java.util.*;
import java.time.Instant;
public record RatingHistoryResponse(UUID id, UUID battleId, int oldRating, int newRating, int delta, Instant createdAt) {}
