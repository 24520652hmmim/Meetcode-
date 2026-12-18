package com.meetcode.gateway.config;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.server.*;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import reactor.core.publisher.Mono;
@Component @Order(-2) public class GatewayErrors implements ErrorWebExceptionHandler {
 private final ObjectMapper mapper;
 public GatewayErrors(ObjectMapper mapper){this.mapper=mapper;}
 public Mono<Void> handle(ServerWebExchange exchange,Throwable error){if(exchange.getResponse().isCommitted())return Mono.error(error);
 int status=error instanceof ResponseStatusException response?response.getStatusCode().value():503;
 for(Throwable cause=error;cause!=null;cause=cause.getCause())if(cause instanceof java.util.concurrent.TimeoutException || cause instanceof io.netty.handler.timeout.ReadTimeoutException){status=504;break;}
 String code=switch(status){case 404->"NOT_FOUND";case 403->"ACCESS_DENIED";case 400->"VALIDATION_ERROR";case 413->"UPLOAD_TOO_LARGE";case 415->"UNSUPPORTED_MEDIA_TYPE";case 502->"UPSTREAM_ERROR";case 503->"UPSTREAM_UNAVAILABLE";case 504->"UPSTREAM_TIMEOUT";default->"GATEWAY_ERROR";};
 var id=(UUID)exchange.getAttributes().computeIfAbsent(CorrelationIds.HEADER,k->CorrelationIds.resolve(null));
 if(status>=500)LoggerFactory.getLogger(getClass()).warn("gateway_request_failed requestId={} status={} type={}",id,status,error.getClass().getSimpleName());
 exchange.getResponse().setStatusCode(HttpStatusCode.valueOf(status));exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);exchange.getResponse().getHeaders().set(CorrelationIds.HEADER,id.toString());
 try {byte[] bytes=mapper.writeValueAsBytes(ApiResponse.failure(code,HttpStatus.valueOf(status).getReasonPhrase(),List.of(),id));return exchange.getResponse().writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(bytes)));}catch(java.io.IOException failure){return Mono.error(failure);}
 }
}
