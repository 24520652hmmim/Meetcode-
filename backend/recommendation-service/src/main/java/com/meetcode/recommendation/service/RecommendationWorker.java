package com.meetcode.recommendation.service;

import com.meetcode.recommendation.config.RecommendationSettings;
import com.meetcode.recommendation.domain.Recommendations.*;
import com.meetcode.recommendation.exception.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.meetcode.recommendation.domain.Recommendations.*;

@Component
@ConditionalOnProperty(prefix = "meetcode.recommendation", name = "enabled", havingValue = "true")
public class RecommendationWorker {
    private final RecommendationRuns runs;
    private final SkillEvidence evidence;
    private final SkillProfiles profiles;
    private final CandidateClient catalog;
    private final CandidateRanker ranker;
    private final RecommendationProvider provider;
    private final RecommendationSettings settings;
    private final MeterRegistry metrics;
    private final Clock clock;

    public RecommendationWorker(RecommendationRuns runs, SkillEvidence evidence, SkillProfiles profiles,
                                CandidateClient catalog, CandidateRanker ranker, RecommendationProvider provider,
                                RecommendationSettings settings, MeterRegistry metrics, Clock clock) {
        this.runs = runs;
        this.evidence = evidence;
        this.profiles = profiles;
        this.catalog = catalog;
        this.ranker = ranker;
        this.provider = provider;
        this.settings = settings;
        this.metrics = metrics;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${RECOMMENDATION_WORKER_POLL_MS:1000}",
            initialDelayString = "${RECOMMENDATION_WORKER_INITIAL_DELAY_MS:2000}")
    public void work() {
        runs.claim().ifPresent(run -> {
            var sample = Timer.start(metrics);
            try { generate(run); }
            catch (ApiException unavailable) {
                if ("RECOMMENDATION_CATALOG_UNAVAILABLE".equals(unavailable.code())) {
                    metrics.counter("meetcode.recommendation.run", "outcome", "catalog_unavailable").increment();
                    runs.retryCatalog(run);
                } else {
                    runs.terminate(run, State.FAILED, "GENERATION_UNAVAILABLE");
                }
            }
            catch (RuntimeException failed) {
                metrics.counter("meetcode.recommendation.run", "outcome", "failed").increment();
                runs.terminate(run, State.FAILED, "GENERATION_UNAVAILABLE");
            } finally { sample.stop(metrics.timer("meetcode.recommendation.generation")); }
        });
    }

    private void generate(Run run) {
        if (evidence.version(run.user()) != run.profileVersion() || run.algorithm() != ALGORITHM) {
            runs.terminate(run, State.STALE, null);
            return;
        }
        var profile = profiles.get(run.user(), catalog.taxonomy());
        var now = clock.instant();
        var skills = SkillProfiles.gaps(profile, now);
        boolean hasEvidence = skills.stream().anyMatch(skill -> skill.attemptedCount() > 0);
        var targets = Stream.concat(run.goals().stream(), hasEvidence ? skills.stream().limit(10).map(Skill::skillId) : Stream.empty())
                .distinct().limit(15).toList();
        var difficulties = run.difficulty() != null ? List.of(run.difficulty()) : hasEvidence ? List.<Difficulty>of() : List.of(Difficulty.EASY);
        Pool pool = catalog.candidates(targets, difficulties);
        var unsolved = new HashSet<>(evidence.unsolved(run.user(), pool.candidates().stream().map(Candidate::problemId).toList()));
        var ranked = ranker.rank(pool.candidates(), unsolved, skills, run.goals(), run.difficulty(), now);
        var live = catalog.revalidate(ranked.stream().map(Choice::problemId).toList()).stream()
                .collect(Collectors.toMap(Candidate::problemId, Function.identity()));
        var baseline = ranked.stream().filter(choice -> {
            var candidate = live.get(choice.problemId());
            return candidate != null && candidate.problemVersion() == choice.problemVersion();
        }).toList();

        List<Choice> result = List.of();
        if (hasEvidence && baseline.size() > 1 && settings.geminiEnabled() && !settings.geminiApiKey().isBlank())
            result = model(baseline, skills, live);
        boolean usedModel = !result.isEmpty();
        runs.finish(run, usedModel ? result : CandidateRanker.diverse(baseline, MAX_ITEMS), pool.version(),
                usedModel ? Source.AI_RERANKED : Source.RULE_BASED, usedModel ? settings.model() : null);
        metrics.counter("meetcode.recommendation.run", "outcome", usedModel ? "gemini" : "rules").increment();
    }

    private List<Choice> model(List<Choice> baseline, List<Skill> skills, java.util.Map<java.util.UUID, Candidate> live) {
        var day = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (!runs.reserveModelCall(day)) {
            metrics.counter("meetcode.recommendation.fallback", "reason", "budget").increment();
            return List.of();
        }
        var options = baseline.stream().limit(MAX_MODEL_CANDIDATES).map(choice -> live.get(choice.problemId()))
                .map(candidate -> new RecommendationProvider.Option(candidate.problemId(), candidate.difficulty(), candidate.skillIds())).toList();
        var summary = skills.stream().limit(12).map(skill -> new RecommendationProvider.Evidence(skill.skillId(),
                skill.masteryScore(), skill.confidence(), skill.solvedCount(), CandidateRanker.target(skill))).toList();
        var input = new RecommendationProvider.Input(summary, options, MAX_ITEMS);
        var sample = Timer.start(metrics);
        try {
            var reply = provider.rank(input);
            long cost = (reply.inputTokens() * settings.inputMicrosPerMillion()
                    + reply.outputTokens() * settings.outputMicrosPerMillion() + 999_999) / 1_000_000;
            runs.usage(day, reply.inputTokens(), reply.outputTokens(), cost);
            metrics.counter("meetcode.recommendation.gemini.tokens", "direction", "input").increment(reply.inputTokens());
            metrics.counter("meetcode.recommendation.gemini.tokens", "direction", "output").increment(reply.outputTokens());
            metrics.counter("meetcode.recommendation.gemini.estimated.cost.micros").increment(cost);
            var result = RankingOutput.validate(reply.output(), baseline, input);
            if (result.isEmpty()) metrics.counter("meetcode.recommendation.fallback", "reason", "output").increment();
            return result;
        } catch (RecommendationProvider.Unavailable unavailable) {
            metrics.counter("meetcode.recommendation.fallback", "reason", "provider").increment();
            return List.of();
        } finally { sample.stop(metrics.timer("meetcode.recommendation.gemini.latency")); }
    }
}
