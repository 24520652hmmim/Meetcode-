package com.meetcode.evaluation.integration;

import com.meetcode.common.ApiResponse;
import com.meetcode.evaluation.Fixtures;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;

class InternalJudgeClientTest {
    private final Job job = Fixtures.job(Language.PYTHON);
    private final byte[] input = "2 3\n".getBytes(StandardCharsets.UTF_8);
    private final AtomicReference<String> submissionAuth = new AtomicReference<>();
    private final AtomicReference<String> problemAuth = new AtomicReference<>();
    private HttpServer server;
    private InternalJudgeClient client;

    @BeforeEach void setup() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = new InternalJudgeClient(Fixtures.settings(base), Fixtures.mapper());
    }

    @AfterEach void cleanup() {
        client.close();
        server.stop(0);
    }

    @Test void usesPinnedPathsAndDistinctServiceCredentials() throws Exception {
        String cases = "/internal/v1/problems/" + job.problemId();
        var descriptor = descriptor();
        var pinned = new Manifest(job.problemId(), 3, Mode.EXACT, 1000, 256, List.of(Language.PYTHON),
                InternalJudgeClient.sha256(input), List.of(descriptor));
        server.createContext(executionPath(), exchange -> {
            submissionAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            if (!("attemptId=" + job.attemptId()).equals(exchange.getRequestURI().getQuery())) {
                reply(exchange, 404, "application/json", new byte[0]);
                return;
            }
            var data = new ExecutionData(job.submissionId(), job.attemptId(), job.problemId(), 3, Language.PYTHON,
                    "print(5)", InternalJudgeClient.sha256("print(5)".getBytes(StandardCharsets.UTF_8)), 1000, 256);
            json(exchange, 200, ApiResponse.ok(data, job.correlationId()));
        });
        server.createContext(cases + "/evaluation-data", exchange -> {
            problemAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            if (!"version=3".equals(exchange.getRequestURI().getQuery())) {
                reply(exchange, 404, "application/json", new byte[0]);
                return;
            }
            json(exchange, 200, ApiResponse.ok(pinned, job.correlationId()));
        });
        server.createContext(artifactPath(descriptor), exchange -> {
            exchange.getResponseHeaders().set("X-Content-SHA256", descriptor.inputSha256());
            reply(exchange, 200, "application/octet-stream", input);
        });

        assertThat(client.execution(job, deadline())).isPresent();
        assertThat(client.manifest(job, deadline())).isEqualTo(pinned);
        assertThat(client.artifact(job, descriptor, true, deadline())).isEqualTo(input);
        assertThat(submissionAuth.get()).isEqualTo("Bearer " + Fixtures.SUBMISSION_SECRET);
        assertThat(problemAuth.get()).isEqualTo("Bearer " + Fixtures.PROBLEM_SECRET);
    }

    @Test void onlySpecificTerminalConflictIsSkippable() throws Exception {
        var status = new java.util.concurrent.atomic.AtomicInteger(409);
        server.createContext(executionPath(), exchange -> json(exchange, status.get(),
                ApiResponse.failure("SUBMISSION_ALREADY_TERMINAL", "fixture", List.of(), job.correlationId())));
        assertThat(client.execution(job, deadline())).isEmpty();
        for (int rejected : new int[]{401, 403, 404, 302}) {
            status.set(rejected);
            assertThatThrownBy(() -> client.execution(job, deadline())).isInstanceOf(Failure.class);
        }
    }

    @Test void corruptionAndOversizeAreInfrastructureFailures() {
        var test = descriptor();
        var payload = new AtomicReference<>(new byte[]{1, 2, 3, 4});
        server.createContext(artifactPath(test), exchange -> {
            exchange.getResponseHeaders().set("X-Content-SHA256", test.inputSha256());
            reply(exchange, 200, "application/octet-stream", payload.get());
        });
        assertThatThrownBy(() -> client.artifact(job, test, true, deadline()))
                .isInstanceOf(Failure.class).hasMessage("ARTIFACT_UNAVAILABLE");
        payload.set(new byte[4096]);
        assertThatThrownBy(() -> client.artifact(job, test, true, deadline()))
                .isInstanceOf(Failure.class).hasMessage("ARTIFACT_UNAVAILABLE");
    }

    @Test void retriesTemporaryErrorsWithinABoundedBudget() throws Exception {
        var calls = new AtomicInteger();
        var status = new AtomicInteger(503);
        server.createContext(executionPath(), exchange -> {
            int attempt = calls.incrementAndGet();
            if (status.get() == 503 && attempt == 3) {
                json(exchange, 409, ApiResponse.failure("SUBMISSION_ALREADY_TERMINAL", "fixture",
                        List.of(), job.correlationId()));
            } else {
                json(exchange, status.get(), ApiResponse.failure("FIXTURE", "fixture", List.of(), job.correlationId()));
            }
        });

        assertThat(client.execution(job, deadline())).isEmpty();
        assertThat(calls).hasValue(3);
        calls.set(0);
        status.set(403);
        assertThatThrownBy(() -> client.execution(job, deadline())).isInstanceOf(Failure.class);
        assertThat(calls).hasValue(1);
    }

    private String executionPath() { return "/internal/v1/submissions/" + job.submissionId() + "/execution-data"; }
    private String artifactPath(Case test) {
        return "/internal/v1/problems/" + job.problemId() + "/versions/3/test-cases/" + test.testCaseId() + "/input";
    }
    private Case descriptor() {
        String hash = InternalJudgeClient.sha256(input);
        return new Case(UUID.randomUUID().toString(), Visibility.PUBLIC, 0, hash, hash, input.length, input.length);
    }
    private Deadline deadline() { return Deadline.afterMillis(5000); }

    private void json(HttpExchange exchange, int status, Object body) throws IOException {
        reply(exchange, status, "application/json", Fixtures.mapper().writeValueAsBytes(body));
    }

    private void reply(HttpExchange exchange, int status, String mediaType, byte[] body) throws IOException {
        try (exchange) {
            exchange.getResponseHeaders().set("Content-Type", mediaType);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
