package com.meetcode.submission.config;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.rabbit.config.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.boot.autoconfigure.amqp.RabbitTemplateConfigurer;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods=false) @EnableScheduling @org.springframework.amqp.rabbit.annotation.EnableRabbit
public class SubmissionMessagingConfiguration {
    @Bean RabbitTemplate rabbitTemplate(RabbitTemplateConfigurer configurer,ConnectionFactory factory) {
        var template=new RabbitTemplate();configurer.configure(template,factory);template.setMandatory(true);return template;
    }
    @Bean SimpleRabbitListenerContainerFactory evaluationListenerFactory(ConnectionFactory factory,Environment environment,MeterRegistry metrics) {
        var container=new SimpleRabbitListenerContainerFactory();container.setConnectionFactory(factory);
        int concurrency=environment.getProperty("SUBMISSION_CONSUMER_CONCURRENCY",Integer.class,2);
        int prefetch=environment.getProperty("SUBMISSION_CONSUMER_PREFETCH",Integer.class,5);
        if(concurrency<1 || concurrency>8 || prefetch<1 || prefetch>20) throw new IllegalStateException("Invalid bounded consumer settings");
        container.setConcurrentConsumers(concurrency);container.setMaxConcurrentConsumers(concurrency);container.setPrefetchCount(prefetch);
        container.setAcknowledgeMode(AcknowledgeMode.MANUAL);container.setDefaultRequeueRejected(false);container.setMissingQueuesFatal(false);
        var retry=new RetryTemplate();retry.setRetryPolicy(new SimpleRetryPolicy(3,java.util.Map.of(
                org.springframework.dao.DataAccessException.class,true,org.springframework.transaction.TransactionException.class,true,java.io.IOException.class,true),true));
        var backoff=new ExponentialBackOffPolicy();backoff.setInitialInterval(100);backoff.setMultiplier(2);backoff.setMaxInterval(1000);retry.setBackOffPolicy(backoff);
        retry.registerListener(new org.springframework.retry.RetryListener() {
            @Override public <T,E extends Throwable> boolean open(org.springframework.retry.RetryContext context,org.springframework.retry.RetryCallback<T,E> callback) { return true; }
            @Override public <T,E extends Throwable> void close(org.springframework.retry.RetryContext context,org.springframework.retry.RetryCallback<T,E> callback,Throwable throwable) {}
            @Override public <T,E extends Throwable> void onError(org.springframework.retry.RetryContext context,org.springframework.retry.RetryCallback<T,E> callback,Throwable throwable) {
                metrics.counter("meetcode.submission.consumer.retry").increment();
            }
        });
        container.setAdviceChain(RetryInterceptorBuilder.stateless().retryOperations(retry).recoverer((message,cause) -> {
            metrics.counter("meetcode.submission.consumer.rejected").increment();
            throw new AmqpRejectAndDontRequeueException("Evaluation delivery rejected",true,null);
        }).build());
        // Do not log failed Message bodies or arbitrary worker payloads.
        container.setErrorHandler(failure -> {
            metrics.counter("meetcode.submission.consumer.error").increment();
            throw new AmqpRejectAndDontRequeueException("Evaluation listener failed",true,null);
        });
        return container;
    }
}
