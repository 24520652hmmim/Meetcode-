package com.meetcode.evaluation.sandbox;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.LinkOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Exclusive local lease for a dedicated Docker daemon. The OS releases it on process exit. */
final class JudgeHostLock implements AutoCloseable {
    private final FileChannel channel;
    private final FileLock lock;
    private final UUID identity;

    private JudgeHostLock(FileChannel channel, FileLock lock, UUID identity) {
        this.channel = channel;
        this.lock = lock;
        this.identity = identity;
    }

    static JudgeHostLock acquire(Path path) throws IOException {
        if (!path.isAbsolute()) throw new IllegalArgumentException("Judge host lock path must be absolute");
        FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE, StandardOpenOption.CREATE,
                LinkOption.NOFOLLOW_LINKS);
        try {
            FileLock lock = channel.tryLock();
            if (lock == null) throw new IOException("Another worker owns the judge host lock");
            var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || attributes.fileKey() == null) {
                throw new IOException("Judge host lock requires a regular file with a stable identity");
            }
            var identity = UUID.nameUUIDFromBytes((path.toRealPath() + ":" + attributes.fileKey()).getBytes(UTF_8));
            return new JudgeHostLock(channel, lock, identity);
        } catch (IOException | RuntimeException failure) {
            try {
                channel.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    boolean held() { return lock.isValid(); }
    String identity() { return identity.toString(); }

    @Override public void close() throws IOException { channel.close(); }
}
