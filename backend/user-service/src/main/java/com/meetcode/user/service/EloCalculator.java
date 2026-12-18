package com.meetcode.user.service;

public final class EloCalculator {
    private static final int K = 32;
    private static final int MAX_RATING = 100_000;

    public enum Outcome {
        WIN(1.0), DRAW(0.5), LOSS(0.0);

        private final double score;

        Outcome(double score) { this.score = score; }
    }

    public record Ratings(int first, int second) {}

    private EloCalculator() {}

    public static Ratings calculate(int first, int second, Outcome outcome) {
        if (first < 0 || first > MAX_RATING || second < 0 || second > MAX_RATING)
            throw new IllegalArgumentException("Rating outside the supported range");
        double expected = 1.0 / (1.0 + Math.pow(10.0, (second - first) / 400.0));
        int delta = (int) Math.round(K * (outcome.score - expected));
        int lower = Math.max(-first, second - MAX_RATING);
        int upper = Math.min(MAX_RATING - first, second);
        delta = Math.clamp(delta, lower, upper);
        return new Ratings(first + delta, second - delta);
    }
}
