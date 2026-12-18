package com.meetcode.gateway.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.ApiResponse;
import com.meetcode.common.CorrelationIds;
import com.meetcode.gateway.config.GatewayConfiguration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "GATEWAY_RATE_LIMIT_ENABLED", havingValue = "true")
public class DistributedRateLimit implements GlobalFilter, Ordered {
    private static final RedisScript<Long> TAKE = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('PEXPIRE', KEYS[1], 60000) end
            if count <= tonumber(ARGV[1]) then return 0 end
            return math.max(1, math.ceil(redis.call('PTTL', KEYS[1]) / 1000))
            """, Long.class);
    private final ReactiveStringRedisTemplate redis;
    private final ObjectMapper json;
    private final int login;
    private final int submit;
    private final int refresh;
    private final int run;

    public DistributedRateLimit(ReactiveStringRedisTemplate redis, ObjectMapper json,
            @Value("${GATEWAY_LOGIN_PER_MINUTE:30}") int login, @Value("${GATEWAY_SUBMIT_PER_MINUTE:20}") int submit,
            @Value("${GATEWAY_AI_REFRESH_PER_MINUTE:6}") int refresh,
            @Value("${GATEWAY_CODE_RUNS_PER_MINUTE:10}") int run) {
        if (login < 1 || submit < 1 || refresh < 1 || run < 1) throw new IllegalArgumentException("Rate limits must be positive");
        this.redis = redis;
        this.json = json;
        this.login = login;
        this.submit = submit;
        this.refresh = refresh;
        this.run = run;
    }

    @Override public int getOrder() { return -10; }

    @Override public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var request = exchange.getRequest();
        if (request.getMethod() != HttpMethod.POST) return chain.filter(exchange);
        return switch (request.getPath().value()) {
            case "/api/v1/auth/login" -> {
                var peer = request.getRemoteAddress();
                String address = peer == null || peer.getAddress() == null ? "unknown" : peer.getAddress().getHostAddress();
                yield limit(exchange, chain, "login:" + address, login);
            }
            case "/api/v1/submissions" -> userLimit(exchange, chain, "submit", submit);
            case GatewayConfiguration.CODE_RUN_PATH -> userLimit(exchange, chain, "run", run);
            case "/api/v1/users/me/recommendations/refresh" -> userLimit(exchange, chain, "ai", refresh);
            default -> chain.filter(exchange);
        };
    }

    private Mono<Void> userLimit(ServerWebExchange exchange, GatewayFilterChain chain, String bucket, int quota) {
        return exchange.getPrincipal().ofType(JwtAuthenticationToken.class)
                .flatMap(jwt -> limit(exchange, chain, bucket + ":" + jwt.getToken().getSubject(), quota).thenReturn(true))
                .switchIfEmpty(Mono.defer(() -> reject(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", 0).thenReturn(false)))
                .then();
    }

    private Mono<Void> limit(ServerWebExchange exchange, GatewayFilterChain chain, String bucket, int quota) {
        return redis.execute(TAKE, List.of("meetcode:gateway:rate:v1:" + bucket), List.of(Integer.toString(quota))).next()
                .timeout(Duration.ofMillis(750)).defaultIfEmpty(-1L).onErrorReturn(-1L).flatMap(wait -> {
                    if (wait < 0) return reject(exchange, HttpStatus.SERVICE_UNAVAILABLE, "RATE_LIMIT_UNAVAILABLE", 1);
                    if (wait > 0) return reject(exchange, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", wait);
                    return chain.filter(exchange);
                });
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String code, long wait) {
        UUID id = exchange.getAttributeOrDefault(CorrelationIds.HEADER, UUID.randomUUID());
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().setCacheControl("no-store");
        if (wait > 0) response.getHeaders().set("Retry-After", Long.toString(wait));
        try {
            return response.writeWith(Mono.just(response.bufferFactory().wrap(json.writeValueAsBytes(
                    ApiResponse.failure(code, status.getReasonPhrase(), List.of(), id)))));
        } catch (IOException failure) { return Mono.error(failure); }
    }
}
