package com.meetcode.submission.service;

import com.meetcode.submission.domain.SubmissionTypes.Language;
import com.meetcode.submission.dto.SubmissionDtos.Create;
import com.meetcode.submission.config.SubmissionSettings;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SubmissionRulesTest {
    @Test void preservesSourceAndRejectsInvalidUnicodeAndOversizeUtf8() {
        var settings=mock(SubmissionSettings.class);when(settings.maxSourceBytes()).thenReturn(65536);
        String source="print(1)\r\n";
        assertThatCode(() -> SubmissionRules.validate(new Create("problem-id",Language.PYTHON,source,null),settings,"synthetic-key")).doesNotThrowAnyException();
        assertThat(SubmissionRules.hash(source.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .isNotEqualTo(SubmissionRules.hash(source.replace("\r\n","\n").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThatThrownBy(() -> SubmissionRules.validate(new Create("p",Language.JAVA,"a".repeat(65537),null),settings,null)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> SubmissionRules.validate(new Create("p",Language.JAVA,String.valueOf((char)0xd800),null),settings,null)).isInstanceOf(RuntimeException.class);
    }
}
