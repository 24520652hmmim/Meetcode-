package com.meetcode.gateway.config;

import org.springframework.cloud.gateway.filter.*;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class ProblemUploadLimit implements GlobalFilter,Ordered {
    @Override public int getOrder() { return -100; }
    @Override public Mono<Void> filter(ServerWebExchange exchange,GatewayFilterChain chain) {
        if(exchange.getRequest().getPath().value().matches("/api/v1/problems/[0-9a-fA-F-]{36}/test-cases")
                && exchange.getRequest().getHeaders().getContentLength()>2252800)
            return Mono.error(new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE));
        // Unknown/chunked length is bounded by the downstream multipart parser, never buffered at Gateway.
        return chain.filter(exchange);
    }
}
