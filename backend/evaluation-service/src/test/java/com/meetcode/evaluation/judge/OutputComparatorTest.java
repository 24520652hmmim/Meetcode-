package com.meetcode.evaluation.judge;

import com.meetcode.evaluation.domain.Evaluation.Failure;
import com.meetcode.evaluation.domain.Evaluation.Mode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static com.meetcode.evaluation.judge.OutputComparator.Comparison.*;
import static org.assertj.core.api.Assertions.*;

class OutputComparatorTest {
    private final OutputComparator comparator = new OutputComparator();

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        EXACT                   | '5\\n'      | '5\\n' | true
        EXACT                   | '5\\r\\n'   | '5\\n' | true
        EXACT                   | '5\\r'      | '5\\n' | true
        EXACT                   | '5'        | '5\\n' | false
        EXACT                   | ''         | ''    | true
        EXACT                   | '0'        | '0.0' | false
        TRIM_TRAILING_WHITESPACE| '5\\t \\n'  | '5'   | true
        TRIM_TRAILING_WHITESPACE| ' 5'       | '5'   | false
        TRIM_TRAILING_WHITESPACE| '1  2'     | '1 2' | false
        TRIM_TRAILING_WHITESPACE| '1 \\n2'   | '1\\n2' | false
        TRIM_TRAILING_WHITESPACE| '2\\n1'    | '1\\n2' | false
        EXACT                   | 'Tiếng Việt' | 'Tiếng Việt' | true
        """)
    void deterministicComparison(Mode mode, String stdout, String expected, boolean match) {
        var result = comparator.compare(fixture(stdout), comparator.expected(fixture(expected), mode), mode);
        assertThat(result).isEqualTo(match ? MATCH : MISMATCH);
    }

    @Test void malformedUtf8HasDifferentFailureBoundaries() {
        byte[] malformed = {(byte) 0xc3, 0x28};
        assertThat(comparator.compare(malformed, "", Mode.EXACT)).isEqualTo(INVALID_STDOUT);
        assertThatThrownBy(() -> comparator.expected(malformed, Mode.EXACT)).isInstanceOf(Failure.class);
    }

    private byte[] fixture(String text) {
        return text.replace("\\r", "\r").replace("\\n", "\n").replace("\\t", "\t")
                .getBytes(StandardCharsets.UTF_8);
    }
}
