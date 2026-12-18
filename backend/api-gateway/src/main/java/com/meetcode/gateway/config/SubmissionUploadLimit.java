package com.meetcode.gateway.config;

import java.util.concurrent.atomic.AtomicLong;
import org.springframework.cloud.gateway.filter.*;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.*;
import reactor.core.publisher.*;

@Component
public class SubmissionUploadLimit implements GlobalFilter,Ordered {
    @Override public int getOrder() { return -110; }
    @Override public Mono<Void> filter(ServerWebExchange exchange,GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if(!"POST".equals(exchange.getRequest().getMethod().name())
                || !(path.equals("/api/v1/submissions") || path.equals(GatewayConfiguration.CODE_RUN_PATH))) return chain.filter(exchange);
        if(exchange.getRequest().getHeaders().getContentLength()>524288) return Mono.error(new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE));
        var count=new AtomicLong();
        var request=new ServerHttpRequestDecorator(exchange.getRequest()) {
            @Override public Flux<DataBuffer> getBody() {
                return super.getBody().<DataBuffer>handle((buffer,sink) -> {
                    if(count.addAndGet(buffer.readableByteCount())>524288) {
                        DataBufferUtils.release(buffer);sink.error(new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE));
                    } else sink.next(buffer);
                }).doOnDiscard(DataBuffer.class,DataBufferUtils::release);
            }
        };
        return chain.filter(exchange.mutate().request(request).build());
    }
}
