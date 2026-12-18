package com.meetcode.evaluation.sandbox;

import com.meetcode.evaluation.domain.Evaluation.Failure;
import com.meetcode.evaluation.domain.Evaluation.FailureCode;
import com.meetcode.evaluation.domain.Evaluation.Language;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class RunnerArchive {
    public static final int COMPILED_BYTES = 4 << 20;
    public static final int COMPILE_STDOUT_LIMIT = COMPILED_BYTES + (160 << 10);
    private static final int MAX_CLASSES = 128;
    private static final String CLASS_NAME = "[\\p{L}\\p{N}\\p{M}\\p{Sc}_$][\\p{L}\\p{N}\\p{M}\\p{Sc}\\p{Pc}$]*[.]class";

    private RunnerArchive() {}

    static byte[] pack(Map<String, byte[]> files) {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var archive = new TarArchiveOutputStream(bytes, 10240, StandardCharsets.UTF_8.name())) {
                for (var file : files.entrySet()) {
                    String name = file.getKey();
                    if (!name.matches(CLASS_NAME) && !java.util.Set.of("main.py", "main.cpp", "Main.java", "program", "input").contains(name)) {
                        throw invalid();
                    }
                    var entry = new TarArchiveEntry(name);
                    entry.setMode(name.equals("program") ? 0500 : 0400);
                    entry.setSize(file.getValue().length);
                    archive.putArchiveEntry(entry);
                    archive.write(file.getValue());
                    archive.closeArchiveEntry();
                }
            }
            return bytes.toByteArray();
        } catch (IOException | IllegalArgumentException malformed) {
            throw invalid();
        }
    }

    public static Map<String, byte[]> unpack(Language language, byte[] payload) {
        // Accept only simple regular USTAR entries. Check raw headers before allowing a
        // general tar reader to interpret extension records (PAX/GNU/sparse/long links).
        if (payload.length > COMPILE_STDOUT_LIMIT) throw invalid();
        Map<String, byte[]> files = new HashMap<>();
        int remaining = COMPILED_BYTES;
        int offset = 0;
        try (var archive = new TarArchiveInputStream(new ByteArrayInputStream(payload), StandardCharsets.UTF_8.name())) {
            while (offset + 512 <= payload.length && !zeroBlock(payload, offset)) {
                byte type = payload[offset + 156];
                if (type != '0' && type != 0 || files.size() >= MAX_CLASSES) throw invalid();
                TarArchiveEntry entry = archive.getNextEntry();
                if (entry == null || !entry.isFile() || entry.isSparse() || entry.getSize() < 1
                        || entry.getSize() > remaining) throw invalid();
                String name = entry.getName().replaceFirst("^\\./", "");
                if (language == Language.CPP ? !name.equals("program")
                        : language != Language.JAVA || !name.matches(CLASS_NAME)) throw invalid();
                if (name.getBytes(StandardCharsets.UTF_8).length > 100 || files.containsKey(name)) throw invalid();
                int size = Math.toIntExact(entry.getSize());
                byte[] bytes = archive.readNBytes(size);
                if (bytes.length != size) throw invalid();
                files.put(name, bytes);
                remaining -= size;
                offset += 512 + ((size + 511) / 512) * 512;
            }
        } catch (IOException | IllegalArgumentException malformed) {
            throw invalid();
        }
        if (offset + 1024 > payload.length) throw invalid();
        for (int i = offset; i < payload.length; i++) {
            if (payload[i] != 0) throw invalid();
        }
        String entrypoint = language == Language.CPP ? "program" : "Main.class";
        if (!files.containsKey(entrypoint)) throw invalid();
        return Map.copyOf(files);
    }

    private static boolean zeroBlock(byte[] bytes, int offset) {
        for (int i = offset; i < offset + 512; i++) {
            if (bytes[i] != 0) return false;
        }
        return true;
    }

    private static Failure invalid() { return new Failure(FailureCode.EXECUTION_INFRASTRUCTURE_ERROR); }
}
