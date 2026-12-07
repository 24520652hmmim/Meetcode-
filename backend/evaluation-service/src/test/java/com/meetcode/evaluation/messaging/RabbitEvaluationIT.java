package com.meetcode.evaluation.messaging;

import com.meetcode.evaluation.Fixtures;
import com.meetcode.evaluation.domain.Evaluation.*;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

import static com.meetcode.evaluation.messaging.EvaluationProtocol.*;
import static org.assertj.core.api.Assertions.*;

@Testcontainers
class RabbitEvaluationIT {
    @Container static final RabbitMQContainer BROKER = new RabbitMQContainer("rabbitmq:4.1.6-management-alpine");

    @Test void realBrokerRoutesConfirmsReturnsAndQuarantine() throws Exception {
        var factory = new CachingConnectionFactory(BROKER.getHost(), BROKER.getAmqpPort());
        factory.setUsername(BROKER.getAdminUsername());
        factory.setPassword(BROKER.getAdminPassword());
        factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        factory.setPublisherReturns(true);
        var template = new RabbitTemplate(factory);
        String results = "submission.evaluation.v1";
        String quarantine = "evaluation.requested.quarantine.v1";
        template.execute(channel -> {
            channel.exchangeDeclare(RESULT_EXCHANGE, "topic", true);
            channel.exchangeDeclare(QUARANTINE_EXCHANGE, "topic", true);
            channel.queueDeclare(results, true, false, false, null);
            channel.queueDeclare(quarantine, true, false, false, Map.of("x-queue-type", "quorum"));
            channel.queueBind(results, RESULT_EXCHANGE, STARTED);
            channel.queueBind(results, RESULT_EXCHANGE, COMPLETED);
            channel.queueBind(quarantine, QUARANTINE_EXCHANGE, QUARANTINE_KEY);
            return null;
        });
        var protocol = new EvaluationProtocol(Fixtures.mapper(), 262144);
        var job = Fixtures.job(Language.JAVA);
        var completed = protocol.completed(job, new Result(Verdict.ACCEPTED, 2, 2, 17L, null, null), Fixtures.NOW);
        try (var publisher = new ConfirmedPublisher(template, 1, 3000)) {
            assertThat(publisher.send(RESULT_EXCHANGE, STARTED, protocol.started(job, Fixtures.NOW))).isTrue();
            assertThat(publisher.send(RESULT_EXCHANGE, COMPLETED, completed)).isTrue();
            assertThat(publisher.send(RESULT_EXCHANGE, "evaluation.unbound.v1", completed)).isFalse();
            assertThat(publisher.send(QUARANTINE_EXCHANGE, QUARANTINE_KEY,
                    protocol.quarantine(completed, null, "INVALID_REQUEST"))).isTrue();
            Message started = template.receive(results, 3000);
            assertThat(started).isNotNull();
            assertThat(started.getMessageProperties().getReceivedRoutingKey()).isEqualTo(STARTED);
            Message terminal = template.receive(results, 3000);
            assertThat(terminal).isNotNull();
            assertThat(terminal.getBody()).isEqualTo(completed.getBody());
            assertThat(template.receive(quarantine, 3000)).isNotNull();
        } finally {
            factory.destroy();
        }
    }
}
