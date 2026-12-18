package com.meetcode.evaluation.worker;

import com.meetcode.evaluation.sandbox.DockerSandbox;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class WorkerControl implements ApplicationRunner, HealthIndicator, AutoCloseable {
    public static final String LISTENER_ID = "meetcodeEvaluation";
    private static final Logger log = LoggerFactory.getLogger(WorkerControl.class);

    private final DockerSandbox sandbox;
    private final RabbitListenerEndpointRegistry listeners;
    private final MeterRegistry meters;
    private final AtomicBoolean accepting = new AtomicBoolean();
    private final AtomicInteger active = new AtomicInteger();
    private final Semaphore executionSlots;
    private final ExecutorService lifecycle = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon(true).name("judge-control").factory());

    public WorkerControl(DockerSandbox sandbox, RabbitListenerEndpointRegistry listeners, MeterRegistry meters,
                         int maxConcurrentJobs) {
        this.sandbox = sandbox;
        this.listeners = listeners;
        this.meters = meters;
        executionSlots = new Semaphore(maxConcurrentJobs, true);
        meters.gauge("meetcode.evaluation.worker.active", active);
    }

    @Override public void run(ApplicationArguments args) throws InterruptedException {
        sandbox.initialize();
        if (!sandbox.ready()) {
            log.error("Evaluation admission disabled after judge preflight: {}", sandbox.health().getDetails().get("sandbox"));
            return;
        }
        accepting.set(true);
        var listener = listeners.getListenerContainer(LISTENER_ID);
        try {
            if (listener == null) throw new IllegalStateException("Evaluation listener missing");
            listener.start();
        } catch (RuntimeException failure) {
            pause("broker_start_failed");
        }
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void reconcile() {
        if (!accepting()) return;
        try {
            if (!sandbox.sweep(false)) pause("orphan_unresolved");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            pause("orphan_sweep_interrupted");
        } catch (RuntimeException failure) {
            pause("orphan_sweep_failed");
        }
    }

    public boolean accepting() { return accepting.get() && sandbox.ready(); }
    public AtomicInteger active() { return active; }
    boolean checkoutSlot() throws InterruptedException {
        executionSlots.acquire();
        if (accepting()) return true;
        releaseSlot();
        return false;
    }
    public boolean tryPreviewSlot() throws InterruptedException {
        return executionSlots.tryAcquire(0, TimeUnit.NANOSECONDS);
    }
    public void releaseSlot() { executionSlots.release(); }

    public void checkSandbox() {
        if (!sandbox.ready()) pause("sandbox_unavailable");
    }

    public void pause(String reason) {
        if (!accepting.getAndSet(false)) return;
        meters.counter("meetcode.evaluation.worker.pauses", "reason", reason).increment();
        log.error("Evaluation admission paused: {}. Outstanding work will return to RabbitMQ.", reason);
        lifecycle.execute(() -> {
            var listener = listeners.getListenerContainer(LISTENER_ID);
            if (listener != null) listener.stop();
        });
    }

    @Override public Health health() { return accepting() ? Health.up().build() : Health.outOfService().build(); }

    @Override public void close() { lifecycle.shutdown(); }
}
