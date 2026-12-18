package com.meetcode.evaluation.worker;

import com.meetcode.evaluation.config.EvaluationSettings;
import com.meetcode.evaluation.domain.Deadline;
import com.meetcode.evaluation.domain.Evaluation.*;
import com.meetcode.evaluation.integration.JudgeData;
import com.meetcode.evaluation.judge.Judge;
import com.meetcode.evaluation.messaging.ConfirmedPublisher;
import com.meetcode.evaluation.messaging.EvaluationProtocol;
import com.rabbitmq.client.Channel;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.TimeUnit;

import static com.meetcode.evaluation.messaging.EvaluationProtocol.*;

public final class EvaluationWorker {
    private final EvaluationSettings settings;
    private final JudgeData data;
    private final Judge judge;
    private final EvaluationProtocol protocol;
    private final ConfirmedPublisher publisher;
    private final WorkerControl control;
    private final MeterRegistry meters;
    private final Clock clock;

    public EvaluationWorker(EvaluationSettings settings, JudgeData data, Judge judge, EvaluationProtocol protocol,
                            ConfirmedPublisher publisher, WorkerControl control, MeterRegistry meters, Clock clock) {
        this.settings = settings;
        this.data = data;
        this.judge = judge;
        this.protocol = protocol;
        this.publisher = publisher;
        this.control = control;
        this.meters = meters;
        this.clock = clock;
    }

    @RabbitListener(id = WorkerControl.LISTENER_ID, queues = REQUEST_QUEUE, autoStartup = "false",
            containerFactory = "evaluationListenerFactory")
    public void receive(Message delivery, Channel channel) {
        if (!control.accepting()) return;
        long start = System.nanoTime();
        control.active().incrementAndGet();
        try {
            if (!control.checkoutSlot()) return;
            try {
                process(delivery, channel);
            } finally {
                control.releaseSlot();
            }
        } catch (InterruptedException interrupted) {
            control.pause("interrupted");
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            control.pause("unresolved_delivery");
        } finally {
            control.active().decrementAndGet();
            meters.timer("meetcode.evaluation.worker.duration").record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            control.checkSandbox();
        }
    }

    private void process(Message delivery, Channel channel) throws IOException, InterruptedException {
        long tag = delivery.getMessageProperties().getDeliveryTag();
        Job job;
        try {
            job = protocol.decode(delivery);
        } catch (EvaluationProtocol.Invalid invalid) {
            quarantine(delivery, null, channel, tag, "INVALID_REQUEST");
            return;
        }
        Deadline deadline = Deadline.afterMillis(settings.maxJobDurationMs());
        Result result;
        try {
            var maybe = data.execution(job, deadline);
            if (maybe.isEmpty()) {
                channel.basicAck(tag, false);
                meters.counter("meetcode.evaluation.worker.terminal.duplicates").increment();
                return;
            }
            var execution = maybe.orElseThrow();
            byte[] source = judge.verifiedSource(job, execution);
            if (!publisher.send(RESULT_EXCHANGE, STARTED, protocol.started(job, clock.instant()))) {
                throw new Failure(FailureCode.INTERNAL_FAILURE);
            }
            result = judge.evaluate(job, execution, source, deadline);
        } catch (Failure controlled) {
            result = Result.systemError(controlled.code());
        } catch (RuntimeException unexpected) {
            result = Result.systemError(FailureCode.INTERNAL_FAILURE);
        }
        if (publisher.send(RESULT_EXCHANGE, COMPLETED, protocol.completed(job, result, clock.instant()))) {
            channel.basicAck(tag, false);
            meters.counter("meetcode.evaluation.worker.verdicts", "verdict", result.verdict().name()).increment();
        } else {
            quarantine(delivery, job, channel, tag, "TERMINAL_PUBLICATION_UNCONFIRMED");
        }
    }

    private void quarantine(Message original, Job job, Channel channel, long tag, String reason)
            throws InterruptedException, IOException {
        if (publisher.send(QUARANTINE_EXCHANGE, QUARANTINE_KEY, protocol.quarantine(original, job, reason))) {
            channel.basicAck(tag, false);
            meters.counter("meetcode.evaluation.worker.quarantine", "reason", reason).increment();
        } else {
            // MANUAL mode leaves this delivery outstanding. Stopping the container closes
            // the channel and returns unacknowledged work to RabbitMQ without a hot loop.
            control.pause("quarantine_unavailable");
        }
    }
}
