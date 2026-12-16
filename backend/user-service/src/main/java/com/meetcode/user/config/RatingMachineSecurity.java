package com.meetcode.user.config;

import com.meetcode.common.MachineToken;
import com.meetcode.security.mvc.SecurityResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Configuration(proxyBeanMethods = false)
public class RatingMachineSecurity {
    @Bean @Order(0)
    SecurityFilterChain ratingMachine(HttpSecurity http, Environment environment, SecurityResponses errors) throws Exception {
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        String hash = environment.getProperty("BATTLE_USER_CALLER_TOKEN_HASH", "");
        if (!hash.isBlank() && !hash.matches("[a-f0-9]{64}"))
            throw new IllegalStateException("Invalid Battle caller credential configuration");
        http.securityMatcher("/internal/**").csrf(csrf -> csrf.disable()).requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.addFilterBefore(new OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                if (!local && (!request.isSecure() || !MachineToken.privatePeer(request.getRemoteAddr()))) {
                    errors.write(request, response, 403, "ACCESS_DENIED", "Private TLS required");
                    return;
                }
                if (!MachineToken.matches(request.getHeader("Authorization"), hash)) {
                    errors.write(request, response, 401, "UNAUTHENTICATED", "Machine authentication required");
                    return;
                }
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken("battle", null,
                        List.of(new SimpleGrantedAuthority("SERVICE_battle"))));
                SecurityContextHolder.setContext(context);
                try { chain.doFilter(request, response); }
                finally { SecurityContextHolder.clearContext(); }
            }
        }, AnonymousAuthenticationFilter.class);
        http.authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.GET, "/internal/v1/users/*/rating")
                .hasAuthority("SERVICE_battle").anyRequest().denyAll());
        return http.build();
    }
}
