package com.meetcode.battle.config;

import com.meetcode.security.mvc.SecurityResponses;
import com.meetcode.common.MachineToken;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableRabbit
@EnableScheduling
@EnableConfigurationProperties(BattleSettings.class)
public class BattleConfiguration {
    @Bean @Order(0)
    SecurityFilterChain battleMachine(HttpSecurity http, BattleSettings settings, SecurityResponses errors,
                                     Environment environment) throws Exception {
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        http.securityMatcher("/internal/v1/battles/**").csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.addFilterBefore(new OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                                       FilterChain chain) throws ServletException, IOException {
                if (!local && (!request.isSecure() || !MachineToken.privatePeer(request.getRemoteAddr()))) {
                    errors.write(request, response, 403, "ACCESS_DENIED", "Private TLS required");
                    return;
                }
                if (!MachineToken.matches(request.getHeader("Authorization"), settings.submissionTokenHash())) {
                    errors.write(request, response, 401, "UNAUTHENTICATED", "Machine authentication required");
                    return;
                }
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(new UsernamePasswordAuthenticationToken("submission", null,
                        List.of(new SimpleGrantedAuthority("SERVICE_submission"))));
                SecurityContextHolder.setContext(context);
                try { chain.doFilter(request, response); } finally { SecurityContextHolder.clearContext(); }
            }
        }, AnonymousAuthenticationFilter.class);
        http.authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.POST, "/internal/v1/battles/*/admission")
                .hasAuthority("SERVICE_submission").anyRequest().denyAll());
        return http.build();
    }

    @Bean @Order(1)
    SecurityFilterChain battleApi(HttpSecurity http, JwtAuthenticationConverter converter, SecurityResponses errors)
            throws Exception {
        http.securityMatcher("/api/v1/battles", "/api/v1/battles/**", "/api/v1/matchmaking", "/api/v1/matchmaking/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().hasAnyRole("USER", "ADMIN"))
                .exceptionHandling(ex -> ex.authenticationEntryPoint((req, res, failure) ->
                            errors.write(req, res, 401, "UNAUTHENTICATED", "Authentication required"))
                        .accessDeniedHandler((req, res, failure) ->
                            errors.write(req, res, 403, "ACCESS_DENIED", "Access denied")))
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((req, res, failure) ->
                            errors.write(req, res, 401, "UNAUTHENTICATED", "Invalid access token")));
        return http.build();
    }

    @Bean @Order(2)
    SecurityFilterChain battleSocketUpgrade(HttpSecurity http, Environment environment) throws Exception {
        boolean enabled = environment.getProperty("meetcode.battle.enabled", Boolean.class, false)
                && environment.getProperty("meetcode.battle.realtime-enabled", Boolean.class, false);
        http.securityMatcher("/ws/battles").csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    if (enabled) auth.requestMatchers(HttpMethod.GET, "/ws/battles").permitAll();
                    auth.anyRequest().denyAll();
                });
        return http.build();
    }
}
