package com.meetcode.evaluation;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.meetcode.evaluation.config.EvaluationSettings;
import com.meetcode.evaluation.domain.Evaluation.*;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public final class Fixtures {
    public static final String PROBLEM = "527dd59c-b32a-4718-9f63-8c0c54e44e13";
    public static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");
    public static final String SUBMISSION_SECRET = "s".repeat(43);
    public static final String PROBLEM_SECRET = "p".repeat(43);

    private Fixtures() {}

    public static Job job(Language language) {
        return new Job(1, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), PROBLEM, 3, language, NOW);
    }

    public static EvaluationSettings settings(URI base) {
        return new EvaluationSettings(true, URI.create("unix:///var/run/docker.sock"), "", "fixture",
                base, base, SUBMISSION_SECRET, PROBLEM_SECRET, image("1"), image("2"), image("3"),
                1000, 3000, 3000, 15000, 1, 1152, 1, 262144, 180000, 1000, 420, true);
    }

    public static String image(String digit) { return "sha256:" + digit.repeat(64); }

    public static ObjectMapper mapper() {
        return new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .setSerializationInclusion(JsonInclude.Include.NON_NULL);
    }
}
