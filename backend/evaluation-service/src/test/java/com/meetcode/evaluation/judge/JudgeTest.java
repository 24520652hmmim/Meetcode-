package com.meetcode.evaluation.judge;

import com.meetcode.evaluation.Fixtures;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.integration.InternalJudgeClient;
import com.meetcode.evaluation.integration.JudgeData;
import com.meetcode.evaluation.sandbox.SandboxRuntime;
import com.meetcode.evaluation.sandbox.SandboxRuntime.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JudgeTest {
    private final JudgeData data = mock(JudgeData.class);
    private final SandboxRuntime sandbox = mock(SandboxRuntime.class);
    private final RunnerExecutors.Python python = new RunnerExecutors.Python(sandbox, Fixtures.image("1"));
    private final RunnerExecutors.Cpp cpp = new RunnerExecutors.Cpp(sandbox, Fixtures.image("2"), 15000);
    private final RunnerExecutors.Java java = new RunnerExecutors.Java(sandbox, Fixtures.image("3"), 15000);
    private final ExecutorFactory factory = new ExecutorFactory(List.of(python, cpp, java));
    private final Judge judge = new Judge(data, factory, Fixtures.settings(URI.create("http://127.0.0.1")));
    private final Job job = Fixtures.job(Language.PYTHON);
    private final byte[] source = "print(sum(map(int, input().split())))\n".getBytes(StandardCharsets.UTF_8);
    private final byte[] stdin = "2 3\n".getBytes(StandardCharsets.UTF_8);
    private final byte[] expected = "5\n".getBytes(StandardCharsets.UTF_8);
    private final String hash = InternalJudgeClient.sha256(source);
    private final Case first = testCase(0, Visibility.PUBLIC);
    private final Case second = testCase(1, Visibility.HIDDEN);
    private final ExecutionData execution = execution(hash);

    @BeforeEach void data() throws InterruptedException {
        when(data.manifest(eq(job), any())).thenReturn(manifest(3, List.of(first, second)));
        when(data.artifact(eq(job), any(), eq(true), any())).thenReturn(stdin);
        when(data.artifact(eq(job), any(), eq(false), any())).thenReturn(expected);
    }

    @Test void allPassAndMetricsUseMaxima() throws InterruptedException {
        when(sandbox.run(any(), any())).thenReturn(exited(expected, 12L, 401L), exited(expected, 34L, null));
        byte[] verified = judge.verifiedSource(job, execution);
        var result = judge.evaluate(job, execution, verified, Deadline.afterMillis(10000));
        assertThat(result).isEqualTo(new Result(Verdict.ACCEPTED, 2, 2, 34L, 401L, null));

        var invocations = ArgumentCaptor.forClass(Invocation.class);
        verify(sandbox, times(2)).run(invocations.capture(), any());
        assertThat(invocations.getAllValues()).allSatisfy(invocation -> {
            assertThat(invocation.stage()).isEqualTo(Stage.RUN);
            assertThat(invocation.files()).containsOnlyKeys("main.py", "input");
            assertThat(invocation.files().get("input")).isEqualTo(stdin);
        });
    }

    @Test void reportsOnlyObservedPassesAndStopsAtFirstFailure() throws InterruptedException {
        when(sandbox.run(any(), any())).thenReturn(exited(new byte[]{'0'}, 9L, null));
        var result = judge.evaluate(job, execution, source, Deadline.afterMillis(10000));
        assertThat(result).isEqualTo(new Result(Verdict.WRONG_ANSWER, 0, 2, 9L, null, null));
        verify(data, never()).artifact(eq(job), eq(second), anyBoolean(), any());
    }

    @Test void laterFailurePreservesPassedCount() throws InterruptedException {
        when(sandbox.run(any(), any())).thenReturn(exited(expected, 10L, null),
                new Observation(Outcome.DEADLINE, -1, new byte[0], 1000L, 500L));
        assertThat(judge.evaluate(job, execution, source, Deadline.afterMillis(10000)))
                .isEqualTo(new Result(Verdict.TIME_LIMIT_EXCEEDED, 1, 2, 1000L, 500L, null));
    }

    @Test void rejectsWrongVersionOrderAndNegativeMetrics() throws InterruptedException {
        when(data.manifest(eq(job), any())).thenReturn(manifest(4, List.of(first, second)),
                manifest(3, List.of(second, first)), manifest(3, List.of(first, second)));
        var deadline = Deadline.afterMillis(10000);
        assertThatThrownBy(() -> judge.evaluate(job, execution, source, deadline)).isInstanceOf(Failure.class);
        assertThatThrownBy(() -> judge.evaluate(job, execution, source, deadline)).isInstanceOf(Failure.class);
        verifyNoInteractions(sandbox);
        when(sandbox.run(any(), any())).thenReturn(exited(expected, -1L, null));
        assertThatThrownBy(() -> judge.evaluate(job, execution, source, deadline)).isInstanceOf(Failure.class);
    }

    @Test void validatesSourceAndFactory() {
        assertThatThrownBy(() -> judge.verifiedSource(job, execution("wrong")))
                .isInstanceOf(Failure.class).hasMessage("INTERNAL_FAILURE");
        assertThat(execution.toString()).doesNotContain("print");
        assertThat(factory.get(Language.PYTHON)).isSameAs(python);
        assertThat(factory.get(Language.CPP)).isSameAs(cpp);
        assertThat(factory.get(Language.JAVA)).isSameAs(java);
        assertThatIllegalArgumentException().isThrownBy(() -> new ExecutorFactory(List.of(python, cpp)));
        assertThatIllegalArgumentException().isThrownBy(() -> new ExecutorFactory(List.of(python, cpp, java, cpp)));
    }

    private ExecutionData execution(String checksum) {
        return new ExecutionData(job.submissionId(), job.attemptId(), job.problemId(), 3, job.language(),
                new String(source, StandardCharsets.UTF_8), checksum, 1000, 256);
    }

    private Case testCase(int order, Visibility visibility) {
        return new Case(UUID.randomUUID().toString(), visibility, order, InternalJudgeClient.sha256(stdin),
                InternalJudgeClient.sha256(expected), stdin.length, expected.length);
    }

    private Manifest manifest(long version, List<Case> cases) {
        return new Manifest(job.problemId(), version, Mode.EXACT, 1000, 256, List.of(Language.PYTHON), hash, cases);
    }

    private Observation exited(byte[] stdout, Long time, Long memory) {
        return new Observation(Outcome.EXITED, 0, stdout, time, memory);
    }
}
