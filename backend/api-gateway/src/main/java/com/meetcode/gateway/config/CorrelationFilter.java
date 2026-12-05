package com.meetcode.gateway.config;
import com.meetcode.common.CorrelationIds;
import org.springframework.stereotype.Component;
import org.springframework.core.Ordered;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;
@Component public class CorrelationFilter implements WebFilter,Ordered {
 public int getOrder(){return Ordered.HIGHEST_PRECEDENCE;}
 public Mono<Void> filter(ServerWebExchange exchange,WebFilterChain chain){var id=CorrelationIds.resolve(exchange.getRequest().getHeaders().getFirst(CorrelationIds.HEADER));
 exchange.getAttributes().put(CorrelationIds.HEADER,id);exchange.getResponse().getHeaders().set(CorrelationIds.HEADER,id.toString());
 var request=exchange.getRequest().mutate().headers(h->{h.set(CorrelationIds.HEADER,id.toString());for(String name:java.util.List.copyOf(h.keySet()))if(name.toLowerCase(java.util.Locale.ROOT).startsWith("x-user-")||name.toLowerCase(java.util.Locale.ROOT).startsWith("x-forwarded-")||name.equalsIgnoreCase("Forwarded")||name.equalsIgnoreCase("X-Real-IP")||name.equalsIgnoreCase("X-Roles")||name.equalsIgnoreCase("X-Authenticated-User"))h.remove(name);}).build();
 return chain.filter(exchange.mutate().request(request).build());}
}
