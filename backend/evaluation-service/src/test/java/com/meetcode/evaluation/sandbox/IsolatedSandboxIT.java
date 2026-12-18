package com.meetcode.evaluation.sandbox;

import com.meetcode.evaluation.Fixtures;
import com.meetcode.evaluation.config.EvaluationSettings;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.judge.CodeExecutor;
import com.meetcode.evaluation.judge.ExecutorFactory;
import com.meetcode.evaluation.judge.RunnerExecutors;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static com.meetcode.evaluation.sandbox.SandboxRuntime.Outcome.*;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "MEETCODE_SANDBOX_IT", matches = "yes")
class IsolatedSandboxIT {
    private static DockerSandbox sandbox;
    private static ExecutorFactory factory;

    @BeforeAll static void start() throws InterruptedException {
        var settings = new EvaluationSettings(true, URI.create(required("EVALUATION_DOCKER_HOST")),
                System.getenv().getOrDefault("EVALUATION_DOCKER_CERT_PATH", ""), required("EVALUATION_SANDBOX_NAMESPACE"),
                URI.create("http://127.0.0.1"), URI.create("http://127.0.0.1"), Fixtures.SUBMISSION_SECRET,
                Fixtures.PROBLEM_SECRET, required("EVALUATION_PYTHON_IMAGE"), required("EVALUATION_CPP_IMAGE"),
                required("EVALUATION_JAVA_IMAGE"), 1000, 5000, 4000, 15000, 1, 1152, 1, 262144,
                180000, 5000, 420, true);
        sandbox = new DockerSandbox(settings, new SimpleMeterRegistry());
        sandbox.initialize();
        assertThat(sandbox.ready()).as("Isolated daemon preflight: %s", sandbox.health()).isTrue();
        factory = new ExecutorFactory(List.of(new RunnerExecutors.Python(sandbox, settings.pythonImage()),
                new RunnerExecutors.Cpp(sandbox, settings.cppImage(), settings.compileTimeoutMs()),
                new RunnerExecutors.Java(sandbox, settings.javaImage(), settings.compileTimeoutMs())));
    }

    @AfterAll static void close() throws Exception {
        if (sandbox != null) sandbox.close();
    }

    @ParameterizedTest @EnumSource(Language.class)
    void allLanguagesReadToEofCompileOnceAndRunFreshCases(Language language) throws Exception {
        Map<Language, String> programs = Map.of(Language.PYTHON,
                "import sys\nprint(sum(map(int, sys.stdin.read().split())))\n",
                Language.CPP, """
                #include <iostream>
                int main() {
                    long value, sum = 0;
                    while (std::cin >> value) sum += value;
                    std::cout << sum << '\\n';
                }
                """, Language.JAVA, """
                import java.util.Scanner;
                public class Main {
                    public static void main(String[] args) {
                        Scanner in = new Scanner(System.in);
                        long sum = 0;
                        while (in.hasNextLong()) sum += in.nextLong();
                        System.out.println(sum);
                    }
                }
                """);
        var job = Fixtures.job(language);
        CodeExecutor executor = factory.get(language);
        var deadline = deadline();
        var compiled = executor.prepare(job, bytes(programs.get(language)), deadline);
        assertThat(compiled.failure()).isNull();
        var first = executor.executeCase(job, new Limits(1800, 256), compiled, bytes("2\n3\n"), deadline);
        var second = executor.executeCase(job, new Limits(1800, 256), compiled, bytes(""), deadline);
        assertThat(first.outcome()).isEqualTo(EXITED);
        assertThat(first.exitCode()).isZero();
        assertThat(first.stdout()).isEqualTo(bytes("5\n"));
        assertThat(first.runtimeMs()).isNotNull().isNotNegative();
        assertThat(second.outcome()).isEqualTo(EXITED);
        assertThat(second.exitCode()).isZero();
        assertThat(second.stdout()).isEqualTo(bytes("0\n"));
        assertThat(sandbox.sweep(true)).isTrue();
    }

    @Test void classifiesCompilationRuntimeTimeoutOutputAndScopedOom() throws Exception {
        for (Language language : List.of(Language.CPP, Language.JAVA)) {
            var job = Fixtures.job(language);
            var invalid = factory.get(language).prepare(job, bytes("original invalid fixture"), deadline());
            assertThat(invalid.failure()).isEqualTo(Verdict.COMPILATION_ERROR);
        }
        var failure = python("raise RuntimeError('fixture')\n", 1000, 128);
        assertThat(failure.outcome()).isEqualTo(EXITED);
        assertThat(failure.exitCode()).isNotZero();
        assertThat(python("while True: pass\n", 300, 128).outcome()).isEqualTo(DEADLINE);
        assertThat(python("print('z' * 1100000)", 1000, 128).outcome()).isEqualTo(OUTPUT_LIMIT);
        assertThat(python("x = bytearray(96 * 1024 * 1024)\n", 2000, 32).outcome()).isEqualTo(OOM);
        assertThat(sandbox.sweep(true)).isTrue();
    }

    @Test void observesIsolationWithoutContactingExternalServices() throws Exception {
        String source = """
                import os
                assert os.getuid() == 65532
                assert not os.path.exists('/var/run/docker.sock')
                assert set(os.listdir('/sys/class/net')) == {'lo'}
                assert not os.path.exists('/work/previous-case')
                assert not os.path.exists('/work/expected')
                assert not any(key in os.environ for key in [
                    'RABBITMQ_EVALUATION_PASSWORD', 'EVALUATION_PROBLEM_SERVICE_TOKEN'])
                with open('/work/previous-case', 'w') as marker:
                    marker.write('fixture')
                """;
        assertThat(python(source, 1000, 128).exitCode()).isZero();
        assertThat(python(source, 1000, 128).exitCode()).isZero();
        assertThat(sandbox.sweep(true)).isTrue();
    }

    private SandboxRuntime.Observation python(String program, int timeMs, int memoryMb) throws Exception {
        Job job = Fixtures.job(Language.PYTHON);
        var executor = factory.get(job.language());
        var deadline = deadline();
        return executor.executeCase(job, new Limits(timeMs, memoryMb), executor.prepare(job, bytes(program), deadline),
                new byte[0], deadline);
    }

    private static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing " + key);
        return value;
    }

    private static Deadline deadline() { return Deadline.afterMillis(90000); }
    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }
}
