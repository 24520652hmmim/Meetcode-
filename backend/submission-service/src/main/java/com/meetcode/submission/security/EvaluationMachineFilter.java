package com.meetcode.submission.security;

import com.meetcode.submission.config.SubmissionSettings;
import com.meetcode.submission.service.SubmissionRules;
import com.meetcode.security.mvc.SecurityResponses;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class EvaluationMachineFilter extends OncePerRequestFilter {
    private final SubmissionSettings settings;private final SecurityResponses errors;private final boolean privateNetwork;
    public EvaluationMachineFilter(SubmissionSettings settings,SecurityResponses errors,boolean privateNetwork) { this.settings=settings;this.errors=errors;this.privateNetwork=privateNetwork; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        if(privateNetwork) {
            var peer=java.net.InetAddress.getByName(request.getRemoteAddr());byte[] address=peer.getAddress();
            if(!peer.isLoopbackAddress() && !peer.isSiteLocalAddress() && !(address.length==16 && (address[0]&0xfe)==0xfc)) {
                errors.write(request,response,403,"ACCESS_DENIED","Private network required");return;
            }
        }
        String authorization=request.getHeader("Authorization");String raw=authorization!=null && authorization.startsWith("Bearer ")?authorization.substring(7):null;
        String expected=settings.evaluationTokenHash();
        if(raw==null || !raw.matches("[A-Za-z0-9_-]{43,128}") || expected==null || expected.isEmpty()
                || !MessageDigest.isEqual(SubmissionRules.hash(raw.getBytes(StandardCharsets.US_ASCII)).getBytes(StandardCharsets.US_ASCII),expected.getBytes(StandardCharsets.US_ASCII))) {
            errors.write(request,response,401,"UNAUTHENTICATED","Evaluation machine authentication required");return;
        }
        var context=SecurityContextHolder.createEmptyContext();context.setAuthentication(new UsernamePasswordAuthenticationToken("evaluation",null,List.of(new SimpleGrantedAuthority("SERVICE_evaluation"))));
        SecurityContextHolder.setContext(context);
        try { chain.doFilter(request,response); } finally { SecurityContextHolder.clearContext(); }
    }
}
