package com.meetcode.recommendation.config;

import com.meetcode.security.mvc.SecurityResponses;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.retry.backoff.ExponentialBackOffPolicy;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.transaction.CannotCreateTransactionException;

import java.util.Map;

@Configuration(proxyBeanMethods = false)
public class RecommendationConfiguration {
    @Bean @Order(1)
    SecurityFilterChain recommendationApi(HttpSecurity http, JwtAuthenticationConverter converter,
                                          SecurityResponses errors) throws Exception {
        http.securityMatcher("/api/v1/users/me/skills", "/api/v1/users/me/recommendations", "/api/v1/users/me/recommendations/**",
                        "/actuator/metrics", "/actuator/metrics/**")
                .csrf(csrf -> csrf.disable()).requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.requestMatchers("/actuator/metrics", "/actuator/metrics/**").hasRole("ADMIN")
                        .anyRequest().hasAnyRole("USER", "ADMIN"))
                .exceptionHandling(ex -> ex.authenticationEntryPoint((req, res, failure) ->
                                errors.write(req, res, 401, "UNAUTHENTICATED", "Authentication required"))
                        .accessDeniedHandler((req, res, failure) -> errors.write(req, res, 403, "ACCESS_DENIED", "Access denied")))
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((req, res, failure) -> errors.write(req, res, 401, "UNAUTHENTICATED", "Invalid access token")));
        return http.build();
    }

    @Bean SimpleRabbitListenerContainerFactory recommendationListenerFactory(ConnectionFactory connection) {
        var factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connection);
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(4);
        factory.setDefaultRequeueRejected(false);
        var retry = new RetryTemplate();
        retry.setRetryPolicy(new SimpleRetryPolicy(4, Map.of(DataAccessException.class, true,
                CannotCreateTransactionException.class, true), true));
        var backoff = new ExponentialBackOffPolicy();
        backoff.setInitialInterval(250);
        backoff.setMaxInterval(2000);
        retry.setBackOffPolicy(backoff);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless().retryOperations(retry).recoverer((message, failure) -> {
            throw new AmqpRejectAndDontRequeueException("Recommendation grade could not be processed", true, null);
        }).build());
        return factory;
    }
}
