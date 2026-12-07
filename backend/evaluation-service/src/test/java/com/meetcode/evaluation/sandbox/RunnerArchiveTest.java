package com.meetcode.evaluation.sandbox;

import com.meetcode.evaluation.domain.Evaluation.Failure;
import com.meetcode.evaluation.domain.Evaluation.Language;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class RunnerArchiveTest {
    @Test void compileTransferAcceptsOnlyBoundedExpectedFiles() {
        var archive = RunnerArchive.pack(Map.of("Main.class", new byte[]{4}, "Main$Child.class", new byte[]{5}));
        assertThat(RunnerArchive.unpack(Language.JAVA, archive)).containsOnlyKeys("Main.class", "Main$Child.class");
        assertThatThrownBy(() -> RunnerArchive.unpack(Language.CPP, archive)).isInstanceOf(Failure.class);
        assertThatThrownBy(() -> RunnerArchive.unpack(Language.JAVA, Arrays.copyOf(archive, 513))).isInstanceOf(Failure.class);
    }

    @Test void rejectsTraversalAndLinks() throws IOException {
        assertThatThrownBy(() -> RunnerArchive.unpack(Language.JAVA, tar(new TarArchiveEntry("../Main.class"))))
                .isInstanceOf(Failure.class);
        var link = new TarArchiveEntry("Main.class", (byte) '2');
        link.setLinkName("/etc/passwd");
        assertThatThrownBy(() -> RunnerArchive.unpack(Language.JAVA, tar(link))).isInstanceOf(Failure.class);
    }

    private byte[] tar(TarArchiveEntry entry) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var tar = new TarArchiveOutputStream(bytes)) {
            byte[] contents = entry.isFile() ? new byte[]{1} : new byte[0];
            entry.setSize(contents.length);
            tar.putArchiveEntry(entry);
            tar.write(contents);
            tar.closeArchiveEntry();
        }
        return bytes.toByteArray();
    }
}
