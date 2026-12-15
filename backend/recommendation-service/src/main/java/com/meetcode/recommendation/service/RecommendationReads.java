package com.meetcode.recommendation.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.recommendation.domain.Recommendations.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RecommendationReads {
    private final RecommendationRuns runs;
    private final SkillEvidence evidence;
    private final CandidateClient catalog;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final MeterRegistry metrics;
    private final Clock clock;

    public RecommendationReads(RecommendationRuns runs, SkillEvidence evidence, CandidateClient catalog, StringRedisTemplate redis,
                               ObjectMapper mapper, MeterRegistry metrics, Clock clock) {
        this.runs = runs;
        this.evidence = evidence;
        this.catalog = catalog;
        this.redis = redis;
        this.mapper = mapper;
        this.metrics = metrics;
        this.clock = clock;
    }

    public Snapshot snapshot(UUID user, int limit) {
        var latest = runs.latest(user).orElse(null);
        long version = evidence.version(user);
        if (latest == null) return new Snapshot(null, version, "EMPTY", false, null, null, null, null, List.of());
        var ready = runs.latestReady(user).orElse(null);
        if (ready == null) {
            String status = latest.status() == State.READY ? State.STALE.name() : latest.status().name();
            return new Snapshot(latest.id(), latest.profileVersion(), status, "STALE".equals(status), null, null, null, null, List.of());
        }
        var choices = load(ready);
        var current = catalog.revalidate(choices.stream().map(Choice::problemId).toList()).stream()
                .collect(Collectors.toMap(Candidate::problemId, Function.identity()));
        var unsolved = new HashSet<>(evidence.unsolved(user, choices.stream().map(Choice::problemId).toList()));
        var eligible = choices.stream().filter(choice -> {
            var problem = current.get(choice.problemId());
            return unsolved.contains(choice.problemId()) && problem != null && problem.problemVersion() == choice.problemVersion();
        }).toList();
        var items = eligible.stream().limit(limit).map(choice -> {
            var problem = current.get(choice.problemId());
            return new Item(problem.problemId(), problem.problemVersion(), problem.title(), problem.difficulty(), choice.skillId(),
                    choice.reason(), problem.skillIds(), problem.languages());
        }).toList();
        boolean stale = !latest.id().equals(ready.id()) || ready.profileVersion() != evidence.version(user)
                || ready.algorithm() != com.meetcode.recommendation.domain.Recommendations.ALGORITHM
                || eligible.size() != choices.size() || !ready.expiresAt().isAfter(clock.instant());
        return new Snapshot(ready.id(), ready.profileVersion(), stale ? "STALE" : "READY", stale, ready.source(), ready.model(),
                ready.generatedAt(), ready.expiresAt(), ready.expiresAt().isAfter(clock.instant()) ? items : List.of());
    }

    private List<Choice> load(Run run) {
        String key = "meetcode:recommendation:v1:" + run.user() + ":" + run.profileVersion() + ":" + run.catalogVersion()
                + ":" + run.algorithm() + ":" + run.id();
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null && cached.length() <= 16_384) {
                var result = mapper.readValue(cached, new TypeReference<List<Choice>>() {});
                if (result != null && result.size() <= 10) {
                    metrics.counter("meetcode.recommendation.cache", "outcome", "hit").increment();
                    return result;
                }
            }
        } catch (Exception unavailable) { metrics.counter("meetcode.recommendation.cache", "outcome", "error").increment(); }
        var stored = runs.choices(run);
        metrics.counter("meetcode.recommendation.cache", "outcome", "miss").increment();
        try { redis.opsForValue().set(key, mapper.writeValueAsString(stored), Duration.ofMinutes(30)); }
        catch (Exception unavailable) { metrics.counter("meetcode.recommendation.cache", "outcome", "error").increment(); }
        return stored;
    }
}
