package com.meetcode.battle.config;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;

import java.util.Map;

@Configuration(proxyBeanMethods = false)
public class BattleMessaging {
    @Bean
    SimpleRabbitListenerContainerFactory battleListenerFactory(ConnectionFactory connection) {
        var factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connection);
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(2);
        factory.setDefaultRequeueRejected(false);
        var retry = new RetryTemplate();
        retry.setRetryPolicy(new SimpleRetryPolicy(3, Map.of(
                com.meetcode.battle.exception.ApiException.class, true,
                org.springframework.dao.TransientDataAccessException.class, true,
                org.springframework.transaction.CannotCreateTransactionException.class, true), true));
        var delay = new ExponentialBackOffPolicy();
        delay.setInitialInterval(150);
        delay.setMaxInterval(1000);
        retry.setBackOffPolicy(delay);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless().retryOperations(retry).recoverer((message, failure) -> {
            throw new AmqpRejectAndDontRequeueException("Battle graded delivery failed", true, null);
        }).build());
        factory.setErrorHandler(failure -> {
            throw new AmqpRejectAndDontRequeueException("Battle listener failed", true, null);
        });
        return factory;
    }
}
