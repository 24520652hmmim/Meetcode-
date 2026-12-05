package com.meetcode.user.dto.response;
import java.util.*;
import java.time.Instant;
public record LoginUser(UUID id, String username, String displayName, int rating) {}
