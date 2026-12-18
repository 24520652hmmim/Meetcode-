package com.meetcode.submission.security;

import com.meetcode.common.MachineToken;
import com.meetcode.security.mvc.SecurityResponses;
import com.meetcode.submission.config.SubmissionSettings;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class EvaluationMachineFilter extends OncePerRequestFilter {
    private final SubmissionSettings settings;
    private final SecurityResponses errors;
    private final boolean privateNetwork;
    private final String battleHash;

    public EvaluationMachineFilter(SubmissionSettings settings, SecurityResponses errors,
                                   boolean privateNetwork, String battleHash) {
        this.settings=settings;
        this.errors=errors;
        this.privateNetwork=privateNetwork;
        this.battleHash=battleHash;
        if (!battleHash.isBlank() && battleHash.equals(settings.evaluationTokenHash()))
            throw new IllegalStateException("Battle and Evaluation credentials must be distinct");
    }

    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (privateNetwork && (!request.isSecure() || !MachineToken.privatePeer(request.getRemoteAddr()))) {
            errors.write(request,response,403,"ACCESS_DENIED","Private TLS required");
            return;
        }
        boolean battle = request.getServletPath().startsWith("/internal/v1/battle-submissions/")
                || request.getRequestURI().startsWith(request.getContextPath() + "/internal/v1/battle-submissions/");
        String caller = battle ? "battle" : "evaluation";
        if (!MachineToken.matches(request.getHeader("Authorization"), battle ? battleHash : settings.evaluationTokenHash())) {
            errors.write(request,response,401,"UNAUTHENTICATED","Machine authentication required");
            return;
        }
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(caller,null,
                List.of(new SimpleGrantedAuthority("SERVICE_" + caller))));
        SecurityContextHolder.setContext(context);
        try { chain.doFilter(request,response); } finally { SecurityContextHolder.clearContext(); }
    }
}
