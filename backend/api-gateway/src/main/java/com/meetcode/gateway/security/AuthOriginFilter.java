package com.meetcode.gateway.security;

import com.meetcode.gateway.config.UserRoutePolicy;
import java.util.*;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;

@Component
public class AuthOriginFilter implements WebFilter, Ordered {
    private final Set<String> origins;
    public AuthOriginFilter(Environment environment) {
        this.origins = new HashSet<>(Arrays.stream(environment.getRequiredProperty("AUTH_ALLOWED_ORIGINS")
                .split(",")).map(String::strip).toList());
    }
    @Override public int getOrder() { return Ordered.HIGHEST_PRECEDENCE + 20; }
    @Override public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String suppliedOrigin = exchange.getRequest().getHeaders().getOrigin();
        if (exchange.getRequest().getPath().value().startsWith("/api/v1/") && suppliedOrigin != null && !origins.contains(suppliedOrigin)) {
            return Mono.error(new ResponseStatusException(HttpStatus.FORBIDDEN));
        }
        if (UserRoutePolicy.authMutation(exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value())) {
            String origin = exchange.getRequest().getHeaders().getOrigin();
            exchange.getResponse().getHeaders().setCacheControl("no-store");
            if (origin == null || !origins.contains(origin)) {
                return Mono.error(new ResponseStatusException(HttpStatus.FORBIDDEN));
            }
        }
        return chain.filter(exchange);
    }
}
