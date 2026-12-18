package com.meetcode.user.service;
public record RefreshResult(AuthSession session) {
    public boolean accepted() { return session != null; }
    public static RefreshResult rejected() { return new RefreshResult(null); }
    @Override public String toString() { return "RefreshResult[redacted]"; }
}
