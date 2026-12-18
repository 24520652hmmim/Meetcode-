package com.meetcode.evaluation.judge;

import com.meetcode.evaluation.domain.Evaluation.Failure;
import com.meetcode.evaluation.domain.Evaluation.FailureCode;
import com.meetcode.evaluation.domain.Evaluation.Mode;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

public final class OutputComparator {
    public enum Comparison { MATCH, MISMATCH, INVALID_STDOUT }

    public Comparison compare(byte[] actual, String expected, Mode mode) {
        final String stdout;
        try {
            stdout = normalize(actual, mode);
        } catch (CharacterCodingException invalid) {
            return Comparison.INVALID_STDOUT;
        }
        return stdout.equals(expected) ? Comparison.MATCH : Comparison.MISMATCH;
    }

    public String expected(byte[] bytes, Mode mode) {
        try {
            return normalize(bytes, mode);
        } catch (CharacterCodingException invalid) {
            throw new Failure(FailureCode.ARTIFACT_UNAVAILABLE);
        }
    }

    private String normalize(byte[] bytes, Mode mode) throws CharacterCodingException {
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                .replace("\r\n", "\n").replace('\r', '\n');
        if (mode == Mode.EXACT) return text;
        int end = text.length();
        while (end > 0) {
            char last = text.charAt(end - 1);
            if (last != ' ' && last != '\t' && last != '\n') break;
            end--;
        }
        return text.substring(0, end);
    }
}
