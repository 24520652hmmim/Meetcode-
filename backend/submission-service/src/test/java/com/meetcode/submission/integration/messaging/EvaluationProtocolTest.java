package com.meetcode.submission.integration.messaging;

import com.meetcode.submission.domain.SubmissionTypes.*;
import com.meetcode.submission.integration.messaging.Events.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class EvaluationProtocolTest {
    private Completed result(Status verdict,Integer passed,Integer total) {
        return new Completed(1,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),verdict,passed,total,20L,1024L,Instant.now(),null,List.of());
    }
    @Test void validatesTerminalCountsAndNeverTreatsInfrastructureAsLearnerEvidence() {
        assertThatCode(() -> EvaluationProtocol.validate(result(Status.ACCEPTED,2,2))).doesNotThrowAnyException();
        assertThatThrownBy(() -> EvaluationProtocol.validate(result(Status.ACCEPTED,1,2))).isInstanceOf(EvaluationProtocol.Invalid.class);
        assertThatThrownBy(() -> EvaluationProtocol.validate(result(Status.WRONG_ANSWER,2,2))).isInstanceOf(EvaluationProtocol.Invalid.class);
        assertThatThrownBy(() -> EvaluationProtocol.validate(result(Status.RUNNING,null,null))).isInstanceOf(EvaluationProtocol.Invalid.class);
        assertThat(Status.SYSTEM_ERROR.learnerJudged()).isFalse();
        assertThat(Status.COMPILATION_ERROR.learnerJudged()).isTrue();
    }
    @Test void negativeAndDuplicateCaseMetricsAreRejected() {
        var identity=result(Status.WRONG_ANSWER,0,2);
        var cases=List.of(new CaseResult(0,Visibility.HIDDEN,Status.WRONG_ANSWER,1L,1L),new CaseResult(0,Visibility.HIDDEN,Status.WRONG_ANSWER,1L,1L));
        var duplicate=new Completed(1,identity.eventId(),identity.correlationId(),identity.submissionId(),identity.attemptId(),Status.WRONG_ANSWER,0,2,1L,1L,Instant.now(),null,cases);
        assertThatThrownBy(() -> EvaluationProtocol.validate(duplicate)).isInstanceOf(EvaluationProtocol.Invalid.class);
    }
    @Test void jobAndGradeContractsHaveNoSourceOrHiddenData() throws Exception {
        var mapper=new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
        var now=Instant.now();
        var request=new Requested(1,UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"p-42",3,Language.PYTHON,now);
        var grade=new Graded(1,UUID.randomUUID(),request.submissionId(),UUID.randomUUID(),"p-42",3,Status.ACCEPTED,Difficulty.EASY,List.of("math"),now,now);
        assertThat(mapper.writeValueAsString(request)).doesNotContain("sourceCode","password","expectedOutput","inputKey","token");
        assertThat(mapper.writeValueAsString(grade)).doesNotContain("sourceCode","attemptId","caseResults","HIDDEN","token");
    }

}
