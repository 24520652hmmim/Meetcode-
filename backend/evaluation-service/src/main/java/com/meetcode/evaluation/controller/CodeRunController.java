package com.meetcode.evaluation.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.meetcode.common.ApiResponse;
import com.meetcode.common.CorrelationIds;
import com.meetcode.evaluation.config.EvaluationSettings;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.exception.ApiException;
import com.meetcode.evaluation.integration.InternalJudgeClient;
import com.meetcode.evaluation.integration.WireJson;
import com.meetcode.evaluation.judge.Judge;
import com.meetcode.evaluation.worker.WorkerControl;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(prefix = "evaluation", name = {"enabled", "preview-enabled"}, havingValue = "true")
public class CodeRunController {
    public static final String PATH = "/api/v1/code-runs";
    private static final int MAX_REQUEST_BYTES = 512 * 1024;
    private static final int MAX_TEXT_BYTES = 64 * 1024;

    private final ObjectReader requests;
    private final WorkerControl control;
    private final InternalJudgeClient data;
    private final Judge judge;
    private final EvaluationSettings settings;

    public CodeRunController(ObjectMapper mapper, WorkerControl control, InternalJudgeClient data,
                             Judge judge, EvaluationSettings settings) {
        this.requests = WireJson.strict(mapper).readerFor(RunRequest.class);
        this.control = control;
        this.data = data;
        this.judge = judge;
        this.settings = settings;
    }

    @PostMapping(value = PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<?>> run(HttpServletRequest request) throws InterruptedException {
        var body = read(request);
        if (body == null || !Judge.isCanonicalUuid(body.problemId()) || body.problemVersion() < 1
                || body.language() == null || body.sourceCode() == null || body.sourceCode().isBlank()) {
            throw invalid("A problem, version, language and source code are required");
        }
        boolean sample = body.exampleIndex() != null;
        if (sample ? body.exampleIndex() < 0 || body.stdin() != null || body.expectedOutput() != null : body.stdin() == null) {
            throw invalid("Select one public example or supply custom input");
        }
        byte[] source = encode(body.sourceCode());
        byte[] stdin = sample ? null : encode(body.stdin());
        byte[] expected = body.expectedOutput() == null ? null : encode(body.expectedOutput());
        UUID requestId = (UUID) request.getAttribute(CorrelationIds.HEADER);
        if (!control.accepting()) throw unavailable();
        if (!control.tryPreviewSlot()) {
            return ResponseEntity.status(429).header("Retry-After", "2").cacheControl(CacheControl.noStore())
                    .body(ApiResponse.failure("JUDGE_BUSY", "The judge is busy. Try again shortly", List.of(), requestId));
        }
        try {
            if (!control.accepting()) throw unavailable();
            var deadline = Deadline.afterMillis(Math.min(60_000, settings.maxJobDurationMs()));
            UUID runId = UUID.randomUUID();
            var job = new Job(1, runId, requestId, runId, runId, body.problemId(), body.problemVersion(),
                    body.language(), Instant.now());
            var manifest = data.previewManifest(job, deadline);
            if (!job.problemId().equals(manifest.problemId()) || job.problemVersion() != manifest.problemVersion()
                    || manifest.comparisonMode() == null) throw unavailable();
            if (!manifest.languages().contains(job.language())) throw invalid("This language is disabled for this problem");
            var limits = new Limits(manifest.timeLimitMs(), manifest.memoryLimitMb());
            if (sample) {
                var examples = manifest.manifest().stream().filter(test -> test.visibility() == Visibility.PUBLIC).toList();
                if (body.exampleIndex() >= examples.size()) throw invalid("Public example not found");
                var test = examples.get(body.exampleIndex());
                stdin = data.artifact(job, test, true, deadline);
                expected = data.artifact(job, test, false, deadline);
            }
            var result = judge.preview(job, limits, manifest.comparisonMode(), source, stdin, expected, deadline);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(result, requestId));
        } catch (Failure failure) {
            throw unavailable();
        } finally {
            control.releaseSlot();
            control.checkSandbox();
        }
    }

    private RunRequest read(HttpServletRequest request) {
        if (request.getContentLengthLong() > MAX_REQUEST_BYTES) throw tooLarge();
        try {
            byte[] bytes = request.getInputStream().readNBytes(MAX_REQUEST_BYTES + 1);
            if (bytes.length > MAX_REQUEST_BYTES) throw tooLarge();
            return requests.readValue(bytes);
        } catch (IOException malformed) {
            throw invalid("Invalid code-run request");
        }
    }

    private static byte[] encode(String text) {
        if (text.length() > MAX_TEXT_BYTES) throw tooLarge();
        try {
            var encoded = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(text));
            if (encoded.remaining() > MAX_TEXT_BYTES) throw tooLarge();
            byte[] bytes = new byte[encoded.remaining()];
            encoded.get(bytes);
            return bytes;
        } catch (CharacterCodingException invalidText) {
            throw invalid("Code, input and expected output must be valid UTF-8");
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(400, "VALIDATION_ERROR", message);
    }

    private static ApiException tooLarge() {
        return new ApiException(413, "REQUEST_TOO_LARGE", "Code, input and expected output each have a 64 KiB limit");
    }

    private static ApiException unavailable() {
        return new ApiException(503, "JUDGE_UNAVAILABLE", "The judge could not run this request. Try again later");
    }

    private record RunRequest(String problemId, long problemVersion, Language language, String sourceCode,
                              Integer exampleIndex, String stdin, String expectedOutput) {
        @Override public String toString() { return "RunRequest[redacted]"; }
    }
}
