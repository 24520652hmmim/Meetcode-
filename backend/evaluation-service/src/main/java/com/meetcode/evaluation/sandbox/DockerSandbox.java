package com.meetcode.evaluation.sandbox;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.Container;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;
import com.meetcode.evaluation.config.EvaluationSettings;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.Failure;
import com.meetcode.evaluation.domain.Evaluation.FailureCode;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.meetcode.evaluation.sandbox.ContainerPolicy.MIB;

public final class DockerSandbox implements SandboxRuntime, HealthIndicator, AutoCloseable {
    private static final String NAMESPACE = "com.meetcode.sandbox.namespace";
    private static final String EXECUTION = "com.meetcode.sandbox.execution";
    private static final String EXPIRY = "com.meetcode.sandbox.expires";
    private static final String INSTANCE = "com.meetcode.sandbox.instance";
    private static final String SUBMISSION = "com.meetcode.sandbox.submission";
    private static final String ATTEMPT = "com.meetcode.sandbox.attempt";
    private static final String HOST_LOCK = "com.meetcode.sandbox.host-lock";
    private static final String DAEMON_LABEL = "com.meetcode.judge=";
    private enum State { INITIALIZING, HOST_LOCK_UNAVAILABLE, DAEMON_UNAVAILABLE, IMAGE_UNAVAILABLE, POLICY_UNSUPPORTED, CLEANUP_FAILED, READY }

    private final EvaluationSettings settings;
    private final MeterRegistry meters;
    private final DockerClient docker;
    private final ThreadPoolExecutor actions;
    private final Path hostLockPath;
    private JudgeHostLock hostLock;
    private final String instance = UUID.randomUUID().toString();
    private final java.util.Set<String> active = ConcurrentHashMap.newKeySet();
    private volatile State state = State.INITIALIZING;

    public DockerSandbox(EvaluationSettings settings, MeterRegistry meters) {
        this(settings, meters, "");
    }

    public DockerSandbox(EvaluationSettings settings, MeterRegistry meters, String localLockFile) {
        this.settings = settings;
        this.meters = meters;
        hostLockPath = localLockFile.isBlank() ? null : Path.of(localLockFile);
        if (hostLockPath != null && (!"unix".equals(settings.dockerHost().getScheme())
                || !"Linux".equals(System.getProperty("os.name")))) {
            throw new IllegalArgumentException("Judge host lock requires a local Linux daemon");
        }
        boolean tls = "tcp".equals(settings.dockerHost().getScheme());
        var builder = DefaultDockerClientConfig.createDefaultConfigBuilder().withDockerHost(settings.dockerHost().toString())
                .withDockerTlsVerify(tls).withApiVersion("1.44");
        if (tls) builder.withDockerCertPath(settings.dockerCertPath());
        var config = builder.build();
        var transport = new ApacheDockerHttpClient.Builder().dockerHost(settings.dockerHost())
                .sslConfig(tls ? config.getSSLConfig() : null)
                .connectionTimeout(Duration.ofMillis(settings.connectTimeoutMs()))
                .responseTimeout(Duration.ofMillis(settings.compileTimeoutMs() + 3L * settings.dockerActionTimeoutMs()))
                .maxConnections(5 * settings.maxConcurrentJobs() + 4).build();
        docker = DockerClientImpl.getInstance(config, transport);
        int threads = 2 * settings.maxConcurrentJobs() + 2;
        actions = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS,
                new SynchronousQueue<>(), Thread.ofPlatform().daemon(true).name("judge-docker-", 0).factory());
    }

    public void initialize() throws InterruptedException {
        try {
            if (hostLockPath != null) {
                state = State.HOST_LOCK_UNAVAILABLE;
                hostLock = JudgeHostLock.acquire(hostLockPath);
            }
            state = State.DAEMON_UNAVAILABLE;
            var info = action(() -> docker.infoCmd().exec(), actionDeadline());
            if (!"linux".equals(info.getOsType()) || !"2".equals(info.getCGroupVersion())
                    || !Boolean.TRUE.equals(info.getMemoryLimit()) || !Boolean.TRUE.equals(info.getSwapLimit())
                    || !Boolean.TRUE.equals(info.getCpuCfsQuota()) || info.getSecurityOptions() == null
                    || info.getSecurityOptions().stream().noneMatch(value -> value.startsWith("name=seccomp,profile=builtin"))
                    || info.getSecurityOptions().stream().noneMatch(value -> value.equals("name=apparmor")
                            || value.equals("name=apparmor,profile=default"))
                    || info.getLabels() == null
                    || !List.of(info.getLabels()).contains(DAEMON_LABEL + settings.sandboxNamespace())
                    || info.getNCPU() == null || info.getNCPU() < settings.hostCpuBudget()
                    || info.getMemTotal() == null || info.getMemTotal() < (settings.hostBudgetMb() + 512L) * MIB) {
                state = State.POLICY_UNSUPPORTED;
                return;
            }
            state = State.IMAGE_UNAVAILABLE;
            var images = Map.of(settings.pythonImage(), "python", settings.cppImage(), "cpp", settings.javaImage(), "java");
            for (var entry : images.entrySet()) {
                var image = action(() -> docker.inspectImageCmd(entry.getKey()).exec(), actionDeadline());
                var config = image.getConfig();
                if (!entry.getKey().equals(image.getId()) || !"linux".equals(image.getOs())
                        || !nativeArchitecture(info.getArchitecture(), image.getArch()) || config == null
                        || !"65532:65532".equals(config.getUser()) || config.getHealthcheck() != null
                        || config.getEnv() == null || !List.of(config.getEnv()).contains("MEETCODE_RUNNER=" + entry.getValue())
                        || config.getVolumes() != null && !config.getVolumes().isEmpty()) return;
            }
            state = State.CLEANUP_FAILED;
            if (!sweep(true)) return;
            state = State.POLICY_UNSUPPORTED;
            for (String image : images.keySet()) {
                var probe = new Invocation(null, image, Stage.PROBE, 1000, 256, 1024, Map.of());
                var result = execute(probe, Deadline.afterMillis(6L * settings.dockerActionTimeoutMs() + 1000));
                if (result.outcome() != Outcome.EXITED || result.exitCode() != 0) return;
            }
            state = State.READY;
        } catch (IOException | RuntimeException failure) {
            meters.counter("meetcode.evaluation.sandbox.failures", "stage", state.name()).increment();
        }
    }

    private static boolean nativeArchitecture(String host, String image) {
        return ("x86_64".equals(host) || "amd64".equals(host)) && "amd64".equals(image)
                || ("aarch64".equals(host) || "arm64".equals(host)) && "arm64".equals(image);
    }

    @Override public Observation run(Invocation invocation, Deadline deadline) throws InterruptedException {
        if (!ready()) throw infrastructure();
        return execute(invocation, deadline);
    }

    private Observation execute(Invocation invocation, Deadline deadline) throws InterruptedException {
        String execution = UUID.randomUUID().toString();
        String name = "meetcode-" + settings.sandboxNamespace() + "-" + execution;
        Map<String, String> labels = labels(invocation, execution);
        boolean cppBinary = invocation.stage() == Stage.RUN && settings.cppImage().equals(invocation.image());
        var policy = new ContainerPolicy(invocation, cppBinary);
        String id = null;
        boolean createAttempted = false;
        active.add(execution);
        long start = System.nanoTime();
        try {
            byte[] archive = invocation.stage() == Stage.PROBE ? new byte[0] : RunnerArchive.pack(invocation.files());
            createAttempted = true;
            id = action(() -> {
                try (var command = policy.configure(docker.createContainerCmd(invocation.image()).withName(name).withLabels(labels))) {
                    return command.exec().getId();
                }
            }, deadline);
            final String container = id;
            if (!policy.matches(inspect(id, deadline), invocation, labels)) {
                state = State.POLICY_UNSUPPORTED;
                throw infrastructure();
            }
            return observe(invocation, deadline, archive, container);
        } catch (InterruptedException interrupted) {
            if (createAttempted && id == null) state = State.CLEANUP_FAILED;
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (RuntimeException failure) {
            if (createAttempted && id == null) state = State.CLEANUP_FAILED;
            meters.counter("meetcode.evaluation.sandbox.failures", "stage", invocation.stage().name()).increment();
            throw infrastructure();
        } finally {
            try {
                if (createAttempted) cleanup(id == null ? name : id, labels, true);
            } finally {
                active.remove(execution);
                meters.timer("meetcode.evaluation.sandbox.duration", "stage", invocation.stage().name())
                        .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            }
        }
    }

    private Observation observe(Invocation invocation, Deadline deadline, byte[] archive, String id)
            throws InterruptedException {
        var samples = new RunnerStreams.MemorySamples(invocation.memoryMb() * MIB);
        try (var streams = new RunnerStreams(invocation.stdoutLimit())) {
            docker.attachContainerCmd(id).withStdIn(new ByteArrayInputStream(archive)).withStdOut(true).withStdErr(true)
                    .withFollowStream(true).withLogs(false).exec(streams);
            if (!streams.awaitAttachment(actionNanos(deadline))) throw infrastructure();
            action(() -> { docker.startContainerCmd(id).exec(); return null; }, deadline);
            docker.waitContainerCmd(id).exec(streams.exitObserver());
            long readyAt = streams.awaitReady(actionNanos(deadline));
            if (readyAt == 0) throw infrastructure();
            if (invocation.stage() == Stage.RUN) docker.statsCmd(id).withNoStream(false).exec(samples);
            long runtimeEnd = readyAt + TimeUnit.MILLISECONDS.toNanos(invocation.timeMs());
            var end = streams.awaitEnd(Math.min(runtimeEnd, deadline.expiresAt()));
            long observedAt = System.nanoTime();
            if (end == RunnerStreams.End.BROKEN || deadline.remainingNanos() == 0) throw infrastructure();
            if (end == RunnerStreams.End.CAP) {
                return new Observation(Outcome.OUTPUT_LIMIT, -1, new byte[0], streams.elapsedMs(observedAt), samples.maximumKb());
            }
            var status = inspect(id, deadline).getState();
            if (status == null || status.getError() != null && !status.getError().isEmpty()) throw infrastructure();
            if (Boolean.TRUE.equals(status.getOOMKilled())) {
                return new Observation(Outcome.OOM, -1, new byte[0], streams.elapsedMs(observedAt), samples.maximumKb());
            }
            if (end == RunnerStreams.End.WAIT_EXPIRED && Boolean.TRUE.equals(status.getRunning())) {
                return new Observation(Outcome.DEADLINE, -1, new byte[0], streams.elapsedMs(observedAt), samples.maximumKb());
            }
            long settleEnd = System.nanoTime() + actionNanos(deadline);
            if (!"exited".equals(status.getStatus()) || status.getExitCodeLong() == null
                    || streams.awaitEnd(settleEnd) == RunnerStreams.End.BROKEN
                    || !streams.awaitDrain(settleEnd)) throw infrastructure();
            if (streams.capped()) {
                return new Observation(Outcome.OUTPUT_LIMIT, -1, new byte[0], streams.elapsedMs(observedAt), samples.maximumKb());
            }
            if (!status.getExitCodeLong().equals(streams.exitCode())) throw infrastructure();
            return new Observation(Outcome.EXITED, status.getExitCodeLong(), streams.stdout(),
                    streams.elapsedMs(observedAt), samples.maximumKb());
        } finally {
            samples.closeQuietly();
        }
    }

    private InspectContainerResponse inspect(String id, Deadline deadline) throws InterruptedException {
        return action(() -> docker.inspectContainerCmd(id).exec(), deadline);
    }

    private Map<String, String> labels(Invocation invocation, String execution) {
        var labels = Map.of(NAMESPACE, settings.sandboxNamespace(), EXECUTION, execution, INSTANCE, instance,
                EXPIRY, Long.toString(Instant.now().plusSeconds(settings.orphanGraceSeconds()).getEpochSecond()),
                SUBMISSION, invocation.job() == null ? "probe" : invocation.job().submissionId().toString(),
                ATTEMPT, invocation.job() == null ? "probe" : invocation.job().attemptId().toString());
        if (hostLock == null) return labels;
        var fenced = new HashMap<>(labels);
        fenced.put(HOST_LOCK, hostLock.identity());
        return Map.copyOf(fenced);
    }

    private void cleanup(String id, Map<String, String> labels, boolean force) {
        boolean interrupted = Thread.interrupted();
        long start = System.nanoTime();
        try {
            for (int retry = 0; retry < 2; retry++) {
                try {
                    var current = inspect(id, actionDeadline());
                    if (current.getConfig() == null || current.getConfig().getLabels() == null
                            || !current.getConfig().getLabels().entrySet().containsAll(labels.entrySet())) break;
                    remove(current.getId(), force);
                    return;
                } catch (NotFoundException alreadyGone) {
                    return;
                } catch (InterruptedException stopped) {
                    interrupted = true;
                } catch (RuntimeException ignored) {
                    // Retry a bounded inspection/removal; never broaden ownership.
                }
            }
            state = State.CLEANUP_FAILED;
            meters.counter("meetcode.evaluation.sandbox.failures", "stage", "CLEANUP").increment();
            throw infrastructure();
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
            meters.timer("meetcode.evaluation.sandbox.cleanup").record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
        }
    }

    private void remove(String id, boolean force) throws InterruptedException {
        action(() -> { docker.removeContainerCmd(id).withForce(force).withRemoveVolumes(false).exec(); return null; }, actionDeadline());
        try {
            inspect(id, actionDeadline());
        } catch (NotFoundException absent) {
            return;
        }
        throw infrastructure();
    }

    public boolean sweep(boolean startup) throws InterruptedException {
        List<Container> owned = action(() -> docker.listContainersCmd().withShowAll(true)
                .withLabelFilter(Map.of(NAMESPACE, settings.sandboxNamespace())).exec(), actionDeadline());
        for (Container item : owned) {
            Map<String, String> labels = item.getLabels();
            if (labels == null || !settings.sandboxNamespace().equals(labels.get(NAMESPACE))) continue;
            String execution = labels.get(EXECUTION);
            if (execution == null || active.contains(execution)) continue;
            if (expired(labels) && ("exited".equals(item.getState()) || "created".equals(item.getState()))) {
                var current = inspect(item.getId(), actionDeadline());
                if (current.getState() != null && ("exited".equals(current.getState().getStatus())
                        || "created".equals(current.getState().getStatus()))) {
                    cleanup(item.getId(), labels, false);
                    continue;
                }
            }
            if (startup && expired(labels) && hostLock != null && hostLock.held()
                    && hostLock.identity().equals(labels.get(HOST_LOCK))
                    && !instance.equals(labels.get(INSTANCE))) {
                var previous = inspect(item.getId(), actionDeadline());
                String ownedName = "/meetcode-" + settings.sandboxNamespace() + "-" + execution;
                if (ownedName.equals(previous.getName()) && previous.getState() != null
                        && Boolean.TRUE.equals(previous.getState().getRunning())) {
                    cleanup(item.getId(), labels, true);
                    meters.counter("meetcode.evaluation.sandbox.orphans.recovered").increment();
                    continue;
                }
            }
            // Uncertain ownership blocks local admission.
            if (startup || expired(labels)) return false;
        }
        return true;
    }

    private boolean expired(Map<String, String> labels) {
        try {
            UUID.fromString(labels.get(EXECUTION));
            UUID.fromString(labels.get(INSTANCE));
            return Long.parseLong(labels.get(EXPIRY)) < Instant.now().getEpochSecond();
        } catch (IllegalArgumentException | NullPointerException invalid) {
            return false;
        }
    }

    private Deadline actionDeadline() { return Deadline.afterMillis(settings.dockerActionTimeoutMs()); }
    private long actionNanos(Deadline deadline) {
        return Math.min(deadline.remainingNanos(), TimeUnit.MILLISECONDS.toNanos(settings.dockerActionTimeoutMs()));
    }

    private <T> T action(Callable<T> operation, Deadline deadline) throws InterruptedException {
        long wait = actionNanos(deadline);
        if (wait == 0) throw infrastructure();
        Future<T> future = actions.submit(operation);
        try {
            return future.get(wait, TimeUnit.NANOSECONDS);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof NotFoundException missing) throw missing;
            throw infrastructure();
        } catch (TimeoutException timeout) {
            throw infrastructure();
        } finally {
            future.cancel(true);
        }
    }

    private static Failure infrastructure() { return new Failure(FailureCode.EXECUTION_INFRASTRUCTURE_ERROR); }
    public boolean ready() { return state == State.READY; }
    @Override public Health health() {
        return (ready() ? Health.up() : Health.outOfService()).withDetail("sandbox", state.name()).build();
    }

    @Override public void close() throws IOException {
        actions.shutdownNow();
        try {
            docker.close();
        } finally {
            if (hostLock != null) hostLock.close();
        }
    }
}
