package com.meetcode.evaluation.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.ApiResponse;
import com.meetcode.evaluation.config.EvaluationSettings;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.exception.ApiException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class InternalJudgeClient implements JudgeData, AutoCloseable {
    public static final int ARTIFACT_LIMIT = 1 << 20;
    private static final int JSON_LIMIT = 512 << 10;
    private final HttpClient http;
    private final EvaluationSettings settings;
    private final ObjectMapper mapper;

    public InternalJudgeClient(EvaluationSettings settings, ObjectMapper mapper) {
        this.settings = settings;
        this.mapper = WireJson.strict(mapper);
        http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofMillis(settings.connectTimeoutMs())).version(HttpClient.Version.HTTP_1_1).build();
    }

    @Override
    public Optional<ExecutionData> execution(Job job, Deadline deadline) throws InterruptedException {
        URI uri = path(settings.submissionBaseUrl(), "internal", "v1", "submissions", job.submissionId(), "execution-data")
                .queryParam("attemptId", job.attemptId()).build().encode().toUri();
        var response = get(uri, settings.submissionServiceToken(), "application/json", job, JSON_LIMIT, deadline,
                FailureCode.INTERNAL_FAILURE);
        if (response.statusCode() == 409) {
            ApiResponse<Void> envelope = parse(response, Void.class, FailureCode.INTERNAL_FAILURE);
            if (!envelope.success() && envelope.error() != null
                    && "SUBMISSION_ALREADY_TERMINAL".equals(envelope.error().code())) return Optional.empty();
        }
        return Optional.of(data(response, ExecutionData.class, FailureCode.INTERNAL_FAILURE));
    }

    @Override
    public Manifest manifest(Job job, Deadline deadline) throws InterruptedException {
        URI uri = path(settings.problemBaseUrl(), "internal", "v1", "problems", job.problemId(), "evaluation-data")
                .queryParam("version", job.problemVersion()).build().encode().toUri();
        return data(get(uri, settings.problemServiceToken(), "application/json", job, JSON_LIMIT, deadline,
                FailureCode.ARTIFACT_UNAVAILABLE), Manifest.class, FailureCode.ARTIFACT_UNAVAILABLE);
    }

    public Manifest previewManifest(Job job, Deadline deadline) throws InterruptedException {
        URI uri = path(settings.problemBaseUrl(), "internal", "v1", "problems", job.problemId(), "preview-data")
                .queryParam("version", job.problemVersion()).build().encode().toUri();
        var response = get(uri, settings.problemServiceToken(), "application/json", job, JSON_LIMIT, deadline,
                FailureCode.ARTIFACT_UNAVAILABLE);
        if (response.statusCode() == 404) throw new ApiException(404, "PROBLEM_NOT_FOUND", "Published problem not found");
        if (response.statusCode() == 409)
            throw new ApiException(409, "PROBLEM_VERSION_CHANGED", "Reload the problem to run its current version");
        return data(response, Manifest.class, FailureCode.ARTIFACT_UNAVAILABLE);
    }

    @Override
    public byte[] artifact(Job job, Case test, boolean input, Deadline deadline) throws InterruptedException {
        URI uri = path(settings.problemBaseUrl(), "internal", "v1", "problems", job.problemId(), "versions",
                job.problemVersion(), "test-cases", test.testCaseId(), input ? "input" : "output").build().encode().toUri();
        long size = input ? test.inputBytes() : test.outputBytes();
        String hash = input ? test.inputSha256() : test.outputSha256();
        var response = get(uri, settings.problemServiceToken(), "application/octet-stream", job,
                Math.toIntExact(size), deadline, FailureCode.ARTIFACT_UNAVAILABLE);
        if (response.statusCode() != 200 || !contentType(response, "application/octet-stream")
                || response.body().length != size || !sha256(response.body()).equals(hash)
                || response.headers().firstValue("X-Content-SHA256").filter(hash::equals).isEmpty()) {
            throw new Failure(FailureCode.ARTIFACT_UNAVAILABLE);
        }
        return response.body();
    }

    private HttpResponse<byte[]> get(URI uri, String token, String accept, Job job, int limit, Deadline deadline,
                                     FailureCode code) throws InterruptedException {
        for (int attempt = 0; attempt < 3; attempt++) {
            long timeout = deadline.cappedMillis(settings.readTimeoutMs());
            if (timeout == 0) break;
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofMillis(timeout))
                    .header("Authorization", "Bearer " + token).header("Accept", accept)
                    .header("X-Request-Id", job.correlationId().toString()).GET().build();
            var future = http.sendAsync(request, info -> new BoundedBody(info.statusCode() == 200 ? limit : 8192));
            try {
                var result = future.get(timeout, TimeUnit.MILLISECONDS);
                int status = result.statusCode();
                if (status != 408 && status != 429 && status != 502 && status != 503 && status != 504) return result;
            } catch (ExecutionException failure) {
                if (failure.getCause() instanceof BodyTooLarge) throw new Failure(code);
            } catch (TimeoutException ignored) {
                // Retried within the enclosing deadline.
            } finally {
                future.cancel(true);
            }
            long backoff = 100L << attempt;
            if (attempt == 2 || deadline.cappedMillis(backoff) < backoff) break;
            Thread.sleep(backoff);
        }
        throw new Failure(code);
    }

    private <T> T data(HttpResponse<byte[]> response, Class<T> type, FailureCode code) {
        if (response.statusCode() != 200) throw new Failure(code);
        ApiResponse<T> envelope = parse(response, type, code);
        if (!envelope.success() || envelope.error() != null || envelope.data() == null) throw new Failure(code);
        return envelope.data();
    }

    private <T> ApiResponse<T> parse(HttpResponse<byte[]> response, Class<T> type, FailureCode code) {
        if (!contentType(response, "application/json")) throw new Failure(code);
        try {
            var envelope = mapper.getTypeFactory().constructParametricType(ApiResponse.class, type);
            ApiResponse<T> body = mapper.readValue(response.body(), envelope);
            if (body != null && body.requestId() != null && body.timestamp() != null) return body;
        } catch (IOException ignored) {
            // Never propagate decoder messages containing source or artifacts.
        }
        throw new Failure(code);
    }

    private static boolean contentType(HttpResponse<?> response, String mediaType) {
        return response.headers().firstValue("Content-Type")
                .map(value -> value.split(";", 2)[0].strip().equalsIgnoreCase(mediaType)).orElse(false);
    }

    private static UriComponentsBuilder path(URI base, Object... parts) {
        var builder = UriComponentsBuilder.fromUri(base).replacePath("");
        for (Object part : parts) builder.pathSegment(part.toString());
        return builder;
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    @Override public void close() { http.shutdownNow(); }

    private static final class BodyTooLarge extends IOException {}

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private int remaining;
        private Flow.Subscription subscription;

        BoundedBody(int limit) { remaining = limit; }

        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription inbound) {
            subscription = inbound;
            delegate.onSubscribe(inbound);
        }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) {
                if (buffer.remaining() > remaining) {
                    subscription.cancel();
                    delegate.onError(new BodyTooLarge());
                    return;
                }
                remaining -= buffer.remaining();
            }
            delegate.onNext(buffers);
        }
        @Override public void onError(Throwable error) { delegate.onError(error); }
        @Override public void onComplete() { delegate.onComplete(); }
    }
}
