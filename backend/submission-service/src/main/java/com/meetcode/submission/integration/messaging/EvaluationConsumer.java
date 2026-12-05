package com.meetcode.submission.integration.messaging;

import com.meetcode.submission.service.EvaluationResultService;
import com.rabbitmq.client.Channel;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class EvaluationConsumer {
    private final EvaluationProtocol protocol;private final EvaluationResultService service;private final MeterRegistry metrics;
    public EvaluationConsumer(EvaluationProtocol protocol,EvaluationResultService service,MeterRegistry metrics) { this.protocol=protocol;this.service=service;this.metrics=metrics; }
    @RabbitListener(queues=Events.RESULTS_QUEUE,containerFactory="evaluationListenerFactory",autoStartup="${SUBMISSION_CONSUMER_ENABLED:true}")
    public void receive(Message message,Channel channel) throws java.io.IOException {
        EvaluationResultService.Outcome outcome;
        try { outcome=service.apply(protocol.decode(message)); }
        catch(EvaluationProtocol.Invalid invalid) {
            metrics.counter("meetcode.submission.consumer.invalid").increment();
            channel.basicReject(message.getMessageProperties().getDeliveryTag(),false);return;
        }
        metrics.counter("meetcode.submission.result","outcome",outcome.name().toLowerCase(java.util.Locale.ROOT)).increment();
        long tag=message.getMessageProperties().getDeliveryTag();
        // The transactional service returned through its proxy: DB commit happened before ACK/reject.
        if(outcome==EvaluationResultService.Outcome.CONFLICT) channel.basicReject(tag,false);
        else channel.basicAck(tag,false);
    }
}
