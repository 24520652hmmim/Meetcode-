package com.meetcode.user.config;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.transaction.CannotCreateTransactionException;

import java.util.Map;

@Configuration(proxyBeanMethods = false)
@EnableRabbit
@ConditionalOnProperty(prefix = "meetcode.rating", name = "enabled", havingValue = "true")
public class RatingMessaging {
    @Bean
    SimpleRabbitListenerContainerFactory ratingListenerFactory(ConnectionFactory connection) {
        var factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connection);
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(1);
        factory.setDefaultRequeueRejected(false);
        var retry = new RetryTemplate();
        retry.setRetryPolicy(new SimpleRetryPolicy(4, Map.of(TransientDataAccessException.class, true,
                CannotCreateTransactionException.class, true), true));
        var backoff = new ExponentialBackOffPolicy();
        backoff.setInitialInterval(250);
        backoff.setMaxInterval(2000);
        retry.setBackOffPolicy(backoff);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless().retryOperations(retry).recoverer((message, failure) -> {
            throw new AmqpRejectAndDontRequeueException("Battle rating event could not be processed", true, null);
        }).build());
        return factory;
    }
}
