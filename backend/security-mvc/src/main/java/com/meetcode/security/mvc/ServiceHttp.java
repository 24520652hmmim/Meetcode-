package com.meetcode.security.mvc;

import com.meetcode.common.CorrelationIds;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

/** Bounded HTTP transport for internal calls and the Gemini adapter. One breaker per configured client. */
public final class ServiceHttp {
    private static final Set<Integer> RETRYABLE = Set.of(502, 503, 504);
    private static final Set<String> MANAGED_HEADERS = Set.of("connection", "content-length", "expect", "host", "upgrade");
    private final HttpClient transport;
    private final int responseBytes;
    private final Duration attemptTimeout;
    private final Duration overallTimeout;
    private final Predicate<URI> retryableRead;
    private int failures;
    private long generation;
    private long openedAt;
    private boolean open;
    private boolean probing;

    private ServiceHttp(Duration connect, Duration attempt, Duration overall, int responseBytes, Predicate<URI> retryableRead) {
        transport = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).connectTimeout(connect)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        this.attemptTimeout = attempt;
        this.overallTimeout = overall;
        this.responseBytes = responseBytes;
        this.retryableRead = retryableRead;
    }

    public static RestClient client(String origin, Duration connect, Duration attempt, Duration overall, int responseBytes,
                                    Predicate<URI> retryableRead) {
        var service = new ServiceHttp(connect, attempt, overall, responseBytes, retryableRead);
        return RestClient.builder().baseUrl(origin)
                .requestInterceptor((request, body, execution) -> service.execute(request, body)).build();
    }

    public static RestClient client(String origin, int timeoutMillis, int responseBytes, Predicate<URI> retryableRead) {
        return client(origin, Duration.ofSeconds(1), Duration.ofMillis(timeoutMillis),
                Duration.ofMillis(Math.min(5000, timeoutMillis * 2L)), responseBytes, retryableRead);
    }

    private ClientHttpResponse execute(HttpRequest request, byte[] body) throws IOException {
        long generationAtStart = permit();
        boolean healthy = false;
        try {
            long deadline = System.nanoTime() + overallTimeout.toNanos();
            int attempts = request.getMethod() == HttpMethod.GET && retryableRead.test(request.getURI()) ? 2 : 1;
            String correlation = request.getHeaders().getFirst(CorrelationIds.HEADER);
            String requestId = CorrelationIds.resolve(correlation == null ? MDC.get("requestId") : correlation).toString();
            HttpResponse<byte[]> result;
            try { result = send(request, body, deadline, requestId); }
            catch (IOException failure) {
                if (attempts == 1 || failure instanceof BodyTooLarge || Thread.currentThread().isInterrupted()) throw failure;
                result = null;
            }
            if (attempts == 2 && (result == null || RETRYABLE.contains(result.statusCode()))) {
                result = send(request, body, deadline, requestId);
            }
            healthy = result.statusCode() < 500 && result.statusCode() != 429;
            return new BufferedResponse(result);
        } finally { record(generationAtStart, healthy); }
    }

    private HttpResponse<byte[]> send(HttpRequest request, byte[] body, long deadline, String correlation) throws IOException {
        long remaining = Math.min(deadline - System.nanoTime(), attemptTimeout.toNanos());
        if (remaining <= 0) throw new HttpTimeoutException("Service request timed out");
        var builder = java.net.http.HttpRequest.newBuilder(request.getURI()).timeout(Duration.ofNanos(remaining))
                .method(request.getMethod().name(), body.length == 0 ? BodyPublishers.noBody() : BodyPublishers.ofByteArray(body));
        request.getHeaders().forEach((name, values) -> {
            if (!name.equalsIgnoreCase(CorrelationIds.HEADER) && !MANAGED_HEADERS.contains(name.toLowerCase(java.util.Locale.ROOT)))
                values.forEach(value -> builder.header(name, value));
        });
        builder.header(CorrelationIds.HEADER, correlation);
        var future = transport.sendAsync(builder.build(), ignored -> new BoundedBody(responseBytes));
        try { return future.get(remaining, TimeUnit.NANOSECONDS); }
        catch (TimeoutException failure) { throw new HttpTimeoutException("Service request timed out"); }
        catch (ExecutionException failure) {
            if (failure.getCause() instanceof BodyTooLarge tooLarge) throw tooLarge;
            throw new IOException("Service request failed");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IOException("Service request interrupted");
        } finally { future.cancel(true); }
    }

    private synchronized long permit() throws IOException {
        if (open) {
            if (probing || System.nanoTime() - openedAt < Duration.ofSeconds(15).toNanos())
                throw new IOException("Service circuit is open");
            probing = true;
        }
        return generation;
    }

    private synchronized void record(long observed, boolean healthy) {
        if (observed != generation) return;
        if (probing) {
            probing = false;
            open = !healthy;
            if (open) openedAt = System.nanoTime();
            failures = 0;
            generation++;
        } else if (healthy) {
            failures = 0;
        } else if (++failures >= 5) {
            open = true;
            openedAt = System.nanoTime();
            generation++;
        }
    }

    private record BufferedResponse(HttpResponse<byte[]> response) implements ClientHttpResponse {
        @Override public HttpStatusCode getStatusCode() { return HttpStatusCode.valueOf(response.statusCode()); }
        @Override public String getStatusText() {
            var code = HttpStatus.resolve(response.statusCode());
            return code == null ? "" : code.getReasonPhrase();
        }
        @Override public HttpHeaders getHeaders() {
            var headers = new HttpHeaders();
            response.headers().map().forEach(headers::put);
            return HttpHeaders.readOnlyHttpHeaders(headers);
        }
        @Override public InputStream getBody() { return new ByteArrayInputStream(response.body()); }
        @Override public void close() {}
    }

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
