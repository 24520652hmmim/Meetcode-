package com.meetcode.evaluation.sandbox;

import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.Statistics;
import com.github.dockerjava.api.model.StreamType;
import com.github.dockerjava.api.model.WaitResponse;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.TimeUnit;

final class RunnerStreams implements ResultCallback<Frame> {
    private static final byte[] READY = "MEETCODE_READY_V1\n".getBytes(StandardCharsets.US_ASCII);
    private static final int STDERR_LIMIT = 64 << 10;
    private final int stdoutLimit;
    private final ByteArrayOutputStream stdout = new ByteArrayOutputStream();
    private int stderrBytes;
    private int prefix;
    private Closeable stream;
    private boolean closed;
    private boolean failed;
    private boolean complete;
    private boolean capped;
    private long readyAt;
    private long exitedAt;
    private Long exitCode;
    private Closeable waitStream;

    RunnerStreams(int stdoutLimit) { this.stdoutLimit = stdoutLimit; }

    @Override public synchronized void onStart(Closeable handle) {
        if (closed) closeQuietly(handle);
        else stream = handle;
        notifyAll();
    }

    @Override public synchronized void onNext(Frame frame) {
        if (closed || failed || capped) return;
        byte[] bytes = frame.getPayload();
        if (frame.getStreamType() == StreamType.STDERR) {
            int start = 0;
            while (prefix < READY.length && start < bytes.length) {
                if (bytes[start++] != READY[prefix++]) {
                    failed = true;
                    notifyAll();
                    return;
                }
                if (prefix == READY.length) readyAt = System.nanoTime();
            }
            stderrBytes += bytes.length - start;
            capped = stderrBytes > STDERR_LIMIT;
        } else if (frame.getStreamType() == StreamType.STDOUT) {
            capped = bytes.length > stdoutLimit - stdout.size();
            if (!capped) stdout.write(bytes, 0, bytes.length);
        } else {
            failed = true;
        }
        notifyAll();
    }

    @Override public synchronized void onError(Throwable ignored) {
        failed = true;
        notifyAll();
    }

    @Override public synchronized void onComplete() {
        complete = true;
        notifyAll();
    }

    synchronized boolean awaitAttachment(long nanos) throws InterruptedException {
        long end = System.nanoTime() + nanos;
        while (stream == null && !failed && !complete && end - System.nanoTime() > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, end - System.nanoTime());
        }
        return stream != null && !failed && !complete;
    }

    synchronized long awaitReady(long nanos) throws InterruptedException {
        long end = System.nanoTime() + nanos;
        while (readyAt == 0 && !failed && !complete && end - System.nanoTime() > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, end - System.nanoTime());
        }
        return readyAt;
    }

    enum End { EXITED, CAP, BROKEN, WAIT_EXPIRED }

    synchronized End awaitEnd(long end) throws InterruptedException {
        while (exitCode == null && !failed && !capped && end - System.nanoTime() > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, end - System.nanoTime());
        }
        if (failed) return End.BROKEN;
        if (capped) return End.CAP;
        return exitCode != null ? End.EXITED : End.WAIT_EXPIRED;
    }

    synchronized boolean awaitDrain(long end) throws InterruptedException {
        while (!complete && !failed && !capped && end - System.nanoTime() > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, end - System.nanoTime());
        }
        return (complete || capped) && !failed;
    }

    ResultCallback<WaitResponse> exitObserver() {
        return new ResultCallback<>() {
            @Override public void onStart(Closeable handle) {
                synchronized (RunnerStreams.this) {
                    if (closed) closeQuietly(handle);
                    else waitStream = handle;
                }
            }

            @Override public void onNext(WaitResponse response) {
                synchronized (RunnerStreams.this) {
                    if (response.getStatusCode() == null) {
                        failed = true;
                    } else {
                        exitCode = response.getStatusCode().longValue();
                        exitedAt = System.nanoTime();
                    }
                    RunnerStreams.this.notifyAll();
                }
            }

            @Override public void onError(Throwable ignored) { RunnerStreams.this.onError(ignored); }

            @Override public void onComplete() {
                synchronized (RunnerStreams.this) {
                    if (exitCode == null) failed = true;
                    RunnerStreams.this.notifyAll();
                }
            }

            @Override public void close() { RunnerStreams.this.close(); }
        };
    }

    synchronized Long exitCode() { return exitCode; }
    synchronized boolean capped() { return capped; }
    synchronized byte[] stdout() { return stdout.toByteArray(); }
    synchronized long elapsedMs(long until) {
        long end = exitedAt == 0 ? until : exitedAt;
        return TimeUnit.NANOSECONDS.toMillis(Math.max(0, end - readyAt));
    }

    @Override public void close() {
        Closeable handle;
        Closeable waiter;
        synchronized (this) {
            if (closed) return;
            closed = true;
            handle = stream;
            waiter = waitStream;
        }
        closeQuietly(handle);
        closeQuietly(waiter);
    }

    private static void closeQuietly(Closeable handle) {
        if (handle == null) return;
        try {
            handle.close();
        } catch (IOException | RuntimeException ignored) {
            // The owner still force-removes the container.
        }
    }

    static final class MemorySamples extends ResultCallback.Adapter<Statistics> {
        private final long maxBytes;
        private final AtomicLong max = new AtomicLong();
        private Closeable handle;
        private boolean closed;

        MemorySamples(long maxBytes) { this.maxBytes = maxBytes; }

        @Override public synchronized void onStart(Closeable handle) {
            if (closed) RunnerStreams.closeQuietly(handle);
            else this.handle = handle;
        }

        @Override public void onError(Throwable ignored) {
            // Samples are opportunistic. No sample means no memory metric.
        }

        void closeQuietly() {
            Closeable active;
            synchronized (this) {
                closed = true;
                active = handle;
            }
            RunnerStreams.closeQuietly(active);
        }

        @Override public void onNext(Statistics stats) {
            var memory = stats.getMemoryStats();
            if (memory == null || memory.getUsage() == null) return;
            long bytes = memory.getUsage();
            if (bytes > 0 && bytes <= maxBytes) max.accumulateAndGet(bytes, Math::max);
        }

        Long maximumKb() {
            long bytes = max.get();
            return bytes == 0 ? null : (bytes + 1023) / 1024;
        }
    }
}
