package com.meetcode.evaluation.judge;

import com.meetcode.evaluation.config.EvaluationSettings;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.integration.InternalJudgeClient;
import com.meetcode.evaluation.integration.JudgeData;
import com.meetcode.evaluation.sandbox.SandboxRuntime.Observation;
import com.meetcode.evaluation.sandbox.SandboxRuntime.Outcome;

import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.UUID;

public final class Judge {
    private static final int MAX_SOURCE_BYTES = 65536;
    private static final int MAX_CASES = 100;
    private static final long MAX_TOTAL_ARTIFACT_BYTES = 32L << 20;

    private final JudgeData data;
    private final ExecutorFactory executors;
    private final OutputComparator outputs = new OutputComparator();
    private final EvaluationSettings settings;

    public Judge(JudgeData data, ExecutorFactory executors, EvaluationSettings settings) {
        this.data = data;
        this.executors = executors;
        this.settings = settings;
    }

    public byte[] verifiedSource(Job job, ExecutionData execution) {
        if (!job.submissionId().equals(execution.submissionId()) || !job.attemptId().equals(execution.attemptId())
                || !job.problemId().equals(execution.problemId()) || job.problemVersion() != execution.problemVersion()
                || job.language() != execution.language() || execution.sourceCode() == null
                || execution.sourceCode().isBlank() || execution.sourceCode().length() > MAX_SOURCE_BYTES) {
            throw new Failure(FailureCode.INTERNAL_FAILURE);
        }
        try {
            var encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(execution.sourceCode()));
            byte[] bytes = new byte[encoded.remaining()];
            encoded.get(bytes);
            if (bytes.length > MAX_SOURCE_BYTES || !InternalJudgeClient.sha256(bytes).equals(execution.sourceSha256())) {
                throw new Failure(FailureCode.INTERNAL_FAILURE);
            }
            return bytes;
        } catch (CharacterCodingException invalid) {
            throw new Failure(FailureCode.INTERNAL_FAILURE);
        }
    }

    public Result evaluate(Job job, ExecutionData execution, byte[] source, Deadline deadline) throws InterruptedException {
        var manifest = data.manifest(job, deadline);
        var limits = validate(job, execution, manifest);
        CodeExecutor executor = executors.get(job.language());
        var compilation = executor.prepare(job, source, deadline);
        if (compilation.failure() != null) return new Result(compilation.failure(), null, null, null, null, null);

        int passed = 0;
        int total = manifest.manifest().size();
        Long maxTime = null;
        Long maxMemory = null;
        for (var test : manifest.manifest()) {
            requireBudget(deadline, limits.timeMs());
            byte[] stdin = data.artifact(job, test, true, deadline);
            String expected = outputs.expected(data.artifact(job, test, false, deadline), manifest.comparisonMode());
            requireBudget(deadline, limits.timeMs());
            var observation = executor.executeCase(job, limits, compilation, stdin, deadline);
            maxTime = maximum(maxTime, observation.runtimeMs(), 600_000);
            maxMemory = maximum(maxMemory, observation.memoryKb(), 8_388_608);
            Verdict verdict = verdict(observation, expected, manifest.comparisonMode());
            if (verdict != Verdict.ACCEPTED) return new Result(verdict, passed, total, maxTime, maxMemory, null);
            passed++;
        }
        return new Result(Verdict.ACCEPTED, passed, total, maxTime, maxMemory, null);
    }

    public record PreviewResult(Verdict verdict, String stdout, boolean stdoutTruncated, Long runtimeMs, Long memoryKb) {}

    public PreviewResult preview(Job job, Limits limits, Mode mode, byte[] source, byte[] stdin,
                                 byte[] expected, Deadline deadline) throws InterruptedException {
        var executor = executors.get(job.language());
        String normalized = expected == null ? null : outputs.expected(expected, mode);
        var compilation = executor.prepare(job, source, deadline);
        if (compilation.failure() != null) return new PreviewResult(compilation.failure(), "", false, null, null);
        requireBudget(deadline, limits.timeMs());
        var observation = executor.executeCase(job, limits, compilation, stdin, deadline);
        byte[] stdout = observation.stdout();
        int length = Math.min(stdout.length, 16 * 1024);
        Verdict result = verdict(observation, normalized, mode);
        if (result == Verdict.ACCEPTED && expected == null) result = null;
        return new PreviewResult(result, new String(stdout, 0, length, StandardCharsets.UTF_8),
                length < stdout.length || observation.outcome() == Outcome.OUTPUT_LIMIT,
                observation.runtimeMs(), observation.memoryKb());
    }

    private Limits validate(Job job, ExecutionData execution, Manifest manifest) {
        var limits = new Limits(manifest.timeLimitMs(), manifest.memoryLimitMb());
        int total = manifest.manifest().size();
        if (!job.problemId().equals(manifest.problemId()) || job.problemVersion() != manifest.problemVersion()
                || execution.timeLimitMs() != limits.timeMs() || execution.memoryLimitMb() != limits.memoryMb()
                || manifest.comparisonMode() == null || !isHash(manifest.checksum())
                || !manifest.languages().contains(job.language())
                || new HashSet<>(manifest.languages()).size() != manifest.languages().size()
                || total < 2 || total > MAX_CASES) throw artifactFailure();
        var ids = new HashSet<String>();
        var visibilities = new HashSet<Visibility>();
        long aggregate = 0;
        for (int index = 0; index < total; index++) {
            Case test = manifest.manifest().get(index);
            if (test.order() != index || !isCanonicalUuid(test.testCaseId()) || !ids.add(test.testCaseId())
                    || test.visibility() == null || !isHash(test.inputSha256()) || !isHash(test.outputSha256())
                    || !isArtifactSize(test.inputBytes()) || !isArtifactSize(test.outputBytes())) throw artifactFailure();
            visibilities.add(test.visibility());
            aggregate += test.inputBytes() + test.outputBytes();
        }
        if (aggregate > MAX_TOTAL_ARTIFACT_BYTES || visibilities.size() != Visibility.values().length) throw artifactFailure();
        long compile = job.language() == Language.PYTHON ? 0 : settings.compileTimeoutMs();
        long minimumBudget = compile + (long) total * limits.timeMs();
        if (minimumBudget > settings.maxJobDurationMs() || job.language() == Language.JAVA && limits.memoryMb() < 64) {
            throw new Failure(FailureCode.EXECUTION_INFRASTRUCTURE_ERROR);
        }
        return limits;
    }

    private Verdict verdict(Observation observation, String expected, Mode mode) {
        return switch (observation.outcome()) {
            case OUTPUT_LIMIT -> Verdict.RUNTIME_ERROR;
            case DEADLINE -> Verdict.TIME_LIMIT_EXCEEDED;
            case OOM -> Verdict.MEMORY_LIMIT_EXCEEDED;
            case EXITED -> {
                if (observation.exitCode() != 0) yield Verdict.RUNTIME_ERROR;
                if (expected == null) yield Verdict.ACCEPTED;
                yield switch (outputs.compare(observation.stdout(), expected, mode)) {
                    case MATCH -> Verdict.ACCEPTED;
                    case MISMATCH -> Verdict.WRONG_ANSWER;
                    case INVALID_STDOUT -> Verdict.RUNTIME_ERROR;
                };
            }
        };
    }

    private static void requireBudget(Deadline deadline, int runtimeMs) {
        if (deadline.remainingNanos() < java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(runtimeMs)) {
            throw new Failure(FailureCode.EXECUTION_INFRASTRUCTURE_ERROR);
        }
    }

    private static Long maximum(Long current, Long sample, long ceiling) {
        if (sample == null) return current;
        if (sample < 0 || sample > ceiling) throw new Failure(FailureCode.EXECUTION_INFRASTRUCTURE_ERROR);
        return current == null ? sample : Math.max(current, sample);
    }

    private static boolean isHash(String value) { return value != null && value.matches("[a-f0-9]{64}"); }
    private static boolean isArtifactSize(long size) { return size >= 0 && size <= InternalJudgeClient.ARTIFACT_LIMIT; }
    private static Failure artifactFailure() { return new Failure(FailureCode.ARTIFACT_UNAVAILABLE); }

    public static boolean isCanonicalUuid(String value) {
        try {
            return value != null && value.length() == 36 && UUID.fromString(value).toString().equals(value);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
