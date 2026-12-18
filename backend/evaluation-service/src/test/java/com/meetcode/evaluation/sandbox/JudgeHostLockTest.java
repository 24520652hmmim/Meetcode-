package com.meetcode.evaluation.sandbox;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JudgeHostLockTest {
    @TempDir Path directory;

    @Test void sameDaemonLockCannotBeAcquiredTwiceAndCanBeReusedAfterClose() throws Exception {
        Path file = directory.resolve("judge.lock");
        try (var first = JudgeHostLock.acquire(file)) {
            assertThat(first.held()).isTrue();
            assertThatThrownBy(() -> JudgeHostLock.acquire(file)).isInstanceOf(OverlappingFileLockException.class);
        }
        try (var replacement = JudgeHostLock.acquire(file)) {
            assertThat(replacement.held()).isTrue();
        }
    }
}
