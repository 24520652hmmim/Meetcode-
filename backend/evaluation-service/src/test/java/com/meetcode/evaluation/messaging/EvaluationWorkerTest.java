package com.meetcode.evaluation.messaging;

import com.meetcode.evaluation.Fixtures;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.integration.JudgeData;
import com.meetcode.evaluation.judge.Judge;
import com.meetcode.evaluation.worker.EvaluationWorker;
import com.meetcode.evaluation.worker.WorkerControl;
import com.rabbitmq.client.Channel;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.net.URI;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static com.meetcode.evaluation.messaging.EvaluationProtocol.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EvaluationWorkerTest {
    private final Job job = Fixtures.job(Language.PYTHON);
    private final JudgeData data = mock(JudgeData.class);
    private final Judge judge = mock(Judge.class);
    private final ConfirmedPublisher publisher = mock(ConfirmedPublisher.class);
    private final WorkerControl control = mock(WorkerControl.class);
    private final Channel channel = mock(Channel.class);
    private final EvaluationProtocol protocol = new EvaluationProtocol(Fixtures.mapper(), 262144);
    private final EvaluationWorker worker = new EvaluationWorker(Fixtures.settings(URI.create("http://127.0.0.1")),
            data, judge, protocol, publisher, control, new SimpleMeterRegistry(), Clock.fixed(Fixtures.NOW, ZoneOffset.UTC));

    @BeforeEach void admission() {
        when(control.accepting()).thenReturn(true);
        when(control.active()).thenReturn(new AtomicInteger());
    }

    @Test void acknowledgesOnlyAfterConfirmedTerminalPublication() throws Exception {
        var execution = new ExecutionData(job.submissionId(), job.attemptId(), job.problemId(), job.problemVersion(),
                job.language(), "print(5)", "synthetic", 1000, 256);
        when(data.execution(eq(job), any())).thenReturn(Optional.of(execution));
        when(judge.verifiedSource(job, execution)).thenReturn(new byte[]{1});
        when(judge.evaluate(eq(job), eq(execution), any(), any()))
                .thenReturn(new Result(Verdict.ACCEPTED, 2, 2, 10L, null, null));
        when(publisher.send(eq(RESULT_EXCHANGE), anyString(), any())).thenReturn(true);
        worker.receive(request(Fixtures.mapper().writeValueAsBytes(job)), channel);
        var calls = inOrder(publisher, judge, channel);
        calls.verify(publisher).send(eq(RESULT_EXCHANGE), eq(STARTED), any());
        calls.verify(judge).evaluate(eq(job), eq(execution), any(), any());
        calls.verify(publisher).send(eq(RESULT_EXCHANGE), eq(COMPLETED), any());
        calls.verify(channel).basicAck(7, false);
    }

    @Test void verifiedTerminalDuplicateSkipsExecution() throws Exception {
        when(data.execution(eq(job), any())).thenReturn(Optional.empty());
        worker.receive(request(Fixtures.mapper().writeValueAsBytes(job)), channel);
        verify(channel).basicAck(7, false);
        verifyNoInteractions(judge, publisher);
    }

    @Test void transportFailureLeavesDeliveryUnacknowledgedWhenQuarantineAlsoFails() throws Exception {
        when(data.execution(eq(job), any())).thenThrow(new Failure(FailureCode.INTERNAL_FAILURE));
        worker.receive(request(Fixtures.mapper().writeValueAsBytes(job)), channel);
        var calls = inOrder(publisher, control);
        calls.verify(publisher).send(eq(RESULT_EXCHANGE), eq(COMPLETED), any());
        calls.verify(publisher).send(eq(QUARANTINE_EXCHANGE), eq(QUARANTINE_KEY), any());
        calls.verify(control).pause("quarantine_unavailable");
        verifyNoInteractions(channel);
    }

    @Test void malformedDeliveryRequiresDurableQuarantine() throws Exception {
        when(publisher.send(eq(QUARANTINE_EXCHANGE), eq(QUARANTINE_KEY), any())).thenReturn(true);
        worker.receive(request(new byte[]{0}), channel);
        var calls = inOrder(publisher, channel);
        calls.verify(publisher).send(eq(QUARANTINE_EXCHANGE), eq(QUARANTINE_KEY), any());
        calls.verify(channel).basicAck(7, false);
        verifyNoInteractions(judge, data);
    }

    @Test void protocolIdsStableAndSystemFailureFieldsMatchPhase04() throws Exception {
        var result = Result.systemError(FailureCode.ARTIFACT_UNAVAILABLE);
        var first = protocol.completed(job, result, Fixtures.NOW);
        var second = protocol.completed(job, result, Fixtures.NOW.plusSeconds(1));
        assertThat(first.getMessageProperties().getMessageId()).isEqualTo(second.getMessageProperties().getMessageId());
        assertThat(first.getMessageProperties().getCorrelationId()).isEqualTo(job.correlationId().toString());
        var body = Fixtures.mapper().readTree(first.getBody());
        assertThat(body.get("failureCode").textValue()).isEqualTo("ARTIFACT_UNAVAILABLE");
        assertThat(body.has("passedTestCases")).isFalse();
        assertThat(body.has("caseResults")).isFalse();
    }

    private Message request(byte[] bytes) {
        var props = new MessageProperties();
        props.setReceivedExchange(REQUEST_EXCHANGE);
        props.setReceivedRoutingKey(REQUESTED);
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setType(REQUESTED);
        props.setMessageId(job.eventId().toString());
        props.setCorrelationId(job.correlationId().toString());
        props.setDeliveryTag(7);
        return new Message(bytes, props);
    }
}
