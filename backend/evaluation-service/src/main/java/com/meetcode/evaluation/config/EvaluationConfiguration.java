package com.meetcode.evaluation.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.evaluation.integration.InternalJudgeClient;
import com.meetcode.evaluation.judge.ExecutorFactory;
import com.meetcode.evaluation.judge.Judge;
import com.meetcode.evaluation.judge.RunnerExecutors;
import com.meetcode.evaluation.messaging.ConfirmedPublisher;
import com.meetcode.evaluation.messaging.EvaluationProtocol;
import com.meetcode.evaluation.sandbox.DockerSandbox;
import com.meetcode.evaluation.worker.EvaluationWorker;
import com.meetcode.evaluation.worker.WorkerControl;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.util.List;

@Configuration(proxyBeanMethods = false)
public class EvaluationConfiguration {
    @Bean("evaluationWorker")
    @ConditionalOnProperty(prefix = "evaluation", name = "enabled", havingValue = "false", matchIfMissing = true)
    HealthIndicator disabledWorkerHealth() {
        return () -> Health.up().withDetail("worker", "disabled").build();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "evaluation", name = "enabled", havingValue = "true")
    @EnableConfigurationProperties(EvaluationSettings.class)
    @EnableScheduling
    @EnableRabbit
    static class Enabled {
        @Bean
        DockerSandbox dockerSandbox(EvaluationSettings settings, MeterRegistry meters,
                                    @Value("${evaluation.host-lock-file:}") String lockFile) {
            return new DockerSandbox(settings, meters, lockFile);
        }

        @Bean
        InternalJudgeClient internalJudgeClient(EvaluationSettings settings, ObjectMapper mapper) {
            return new InternalJudgeClient(settings, mapper);
        }

        @Bean
        Judge judge(InternalJudgeClient data, DockerSandbox sandbox, EvaluationSettings settings) {
            var factory = new ExecutorFactory(List.of(new RunnerExecutors.Python(sandbox, settings.pythonImage()),
                    new RunnerExecutors.Cpp(sandbox, settings.cppImage(), settings.compileTimeoutMs()),
                    new RunnerExecutors.Java(sandbox, settings.javaImage(), settings.compileTimeoutMs())));
            return new Judge(data, factory, settings);
        }

        @Bean
        EvaluationProtocol evaluationProtocol(ObjectMapper mapper, EvaluationSettings settings) {
            return new EvaluationProtocol(mapper, settings.maxEventBytes());
        }

        @Bean
        ConfirmedPublisher confirmedPublisher(RabbitTemplate rabbit, EvaluationSettings settings) {
            return new ConfirmedPublisher(rabbit, settings.maxConcurrentJobs(), settings.confirmTimeoutMs());
        }

        @Bean
        SimpleRabbitListenerContainerFactory evaluationListenerFactory(ConnectionFactory connection, EvaluationSettings settings) {
            var factory = new SimpleRabbitListenerContainerFactory();
            factory.setConnectionFactory(connection);
            factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
            factory.setConcurrentConsumers(settings.maxConcurrentJobs());
            factory.setMaxConcurrentConsumers(settings.maxConcurrentJobs());
            factory.setPrefetchCount(1);
            factory.setMissingQueuesFatal(true);
            factory.setContainerCustomizer(container -> {
                container.setForceStop(true);
                container.setShutdownTimeout(settings.maxJobDurationMs()
                        + 12L * settings.dockerActionTimeoutMs() + 9L * settings.confirmTimeoutMs() + 1000);
            });
            return factory;
        }

        @Bean("evaluationWorker")
        WorkerControl workerControl(DockerSandbox sandbox, RabbitListenerEndpointRegistry listeners,
                                    MeterRegistry meters, EvaluationSettings settings) {
            return new WorkerControl(sandbox, listeners, meters, settings.maxConcurrentJobs());
        }

        @Bean
        EvaluationWorker evaluationListener(EvaluationSettings settings, InternalJudgeClient data, Judge judge,
                                            EvaluationProtocol protocol, ConfirmedPublisher publisher,
                                            WorkerControl control, MeterRegistry meters) {
            return new EvaluationWorker(settings, data, judge, protocol, publisher, control, meters, Clock.systemUTC());
        }
    }
}
