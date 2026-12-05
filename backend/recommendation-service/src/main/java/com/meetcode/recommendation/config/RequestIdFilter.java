package com.meetcode.recommendation.config;
import com.meetcode.common.CorrelationIds;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 10)
@Component public class RequestIdFilter extends OncePerRequestFilter {
 protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException {
 var id=CorrelationIds.resolve(req.getHeader(CorrelationIds.HEADER)); req.setAttribute(CorrelationIds.HEADER,id);res.setHeader(CorrelationIds.HEADER,id.toString());
 try(var ignored=MDC.putCloseable("requestId",id.toString())){chain.doFilter(req,res);}
 }
}
