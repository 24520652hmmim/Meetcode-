package com.meetcode.user.dto.response;
import java.util.*;
import java.time.Instant;
public record TokenResponse(String accessToken, String tokenType, long expiresIn, LoginUser user) {
 @Override public String toString() { return "TokenResponse[redacted]"; }}
