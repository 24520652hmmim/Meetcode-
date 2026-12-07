package com.meetcode.evaluation.domain;

import java.util.concurrent.TimeUnit;

public record Deadline(long expiresAt) {
    public static Deadline afterMillis(long millis) {
        return new Deadline(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis));
    }

    public long remainingNanos() {
        return Math.max(0, expiresAt - System.nanoTime());
    }

    public long cappedMillis(long limit) {
        long nanos = remainingNanos();
        if (nanos == 0) return 0;
        return Math.min(limit, Math.max(1, TimeUnit.NANOSECONDS.toMillis(nanos)));
    }
}
