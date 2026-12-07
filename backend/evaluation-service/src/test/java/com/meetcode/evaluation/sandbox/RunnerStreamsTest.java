package com.meetcode.evaluation.sandbox;

import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.StreamType;
import com.github.dockerjava.api.model.WaitResponse;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RunnerStreamsTest {
    @Test void acceptsSplitTrustedMarkerAndWaitsForDaemonExitEvenIfAttachCloses() throws Exception {
        var close = new AtomicBoolean();
        try (var streams = new RunnerStreams(32)) {
            streams.onStart(() -> close.set(true));
            streams.onNext(frame(StreamType.STDERR, "MEETCODE_"));
            streams.onNext(frame(StreamType.STDERR, "READY_V1\nprivate diagnostics"));
            streams.onNext(frame(StreamType.STDOUT, "5\n"));
            streams.onComplete();

            assertThat(streams.awaitReady(0)).isNotZero();
            assertThat(streams.awaitEnd(System.nanoTime())).isEqualTo(RunnerStreams.End.WAIT_EXPIRED);
            var wait = mock(WaitResponse.class);
            when(wait.getStatusCode()).thenReturn(0);
            streams.exitObserver().onNext(wait);

            assertThat(streams.awaitEnd(System.nanoTime())).isEqualTo(RunnerStreams.End.EXITED);
            assertThat(streams.awaitDrain(System.nanoTime())).isTrue();
            assertThat(streams.stdout()).isEqualTo("5\n".getBytes(StandardCharsets.UTF_8));
        }
        assertThat(close).isTrue();
    }

    @Test void stdoutOverflowWakesListenerWithoutGrowingCapture() throws Exception {
        try (var streams = new RunnerStreams(3)) {
            streams.onNext(frame(StreamType.STDERR, "MEETCODE_READY_V1\n"));
            streams.onNext(frame(StreamType.STDOUT, "12"));
            streams.onNext(frame(StreamType.STDOUT, "34"));
            assertThat(streams.awaitEnd(System.nanoTime())).isEqualTo(RunnerStreams.End.CAP);
            assertThat(streams.stdout()).isEqualTo(new byte[]{'1', '2'});
        }
    }

    @Test void rejectsNonRunnerStartAndClosesLateTransport() throws Exception {
        var closed = new AtomicBoolean();
        var streams = new RunnerStreams(32);
        streams.onNext(frame(StreamType.STDERR, "startup error\n"));
        assertThat(streams.awaitReady(0)).isZero();
        assertThat(streams.awaitEnd(System.nanoTime())).isEqualTo(RunnerStreams.End.BROKEN);
        streams.close();
        streams.onStart(() -> closed.set(true));
        assertThat(closed).isTrue();
    }

    private Frame frame(StreamType type, String text) {
        return new Frame(type, text.getBytes(StandardCharsets.UTF_8));
    }
}
