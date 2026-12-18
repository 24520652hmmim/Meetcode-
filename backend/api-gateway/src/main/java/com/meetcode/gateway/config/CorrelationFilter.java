package com.meetcode.gateway.config;

import com.meetcode.common.CorrelationIds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Locale;

@Component
public class CorrelationFilter implements WebFilter, Ordered {
    private static final Logger LOG = LoggerFactory.getLogger(CorrelationFilter.class);

    @Override public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }

    @Override public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var request = exchange.getRequest();
        var id = CorrelationIds.resolve(request.getHeaders().getFirst(CorrelationIds.HEADER));
        exchange.getAttributes().put(CorrelationIds.HEADER, id);
        exchange.getResponse().getHeaders().set(CorrelationIds.HEADER, id.toString());
        String path = request.getPath().value();
        boolean cookieAuth = UserRoutePolicy.authMutation("POST", path);
        long start = System.nanoTime();
        exchange.getResponse().beforeCommit(() -> {
            if (!cookieAuth) exchange.getResponse().getHeaders().remove("Access-Control-Allow-Credentials");
            var status = exchange.getResponse().getStatusCode();
            LOG.atInfo().addKeyValue("requestId", id).addKeyValue("method", request.getMethod().name())
                    .addKeyValue("status", status == null ? 200 : status.value())
                    .addKeyValue("durationMs", java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start))
                    .log("gateway_request");
            return Mono.empty();
        });
        var sanitized = request.mutate().headers(headers -> {
            headers.set(CorrelationIds.HEADER, id.toString());
            for (String name : List.copyOf(headers.keySet())) {
                String lower = name.toLowerCase(Locale.ROOT);
                if (lower.startsWith("x-user-") || lower.startsWith("x-forwarded-") || lower.startsWith("x-service-")
                        || lower.equals("forwarded") || lower.equals("x-real-ip") || lower.equals("x-roles")
                        || lower.equals("x-authenticated-user")) headers.remove(name);
            }
        }).build();
        return chain.filter(exchange.mutate().request(sanitized).build());
    }
}
