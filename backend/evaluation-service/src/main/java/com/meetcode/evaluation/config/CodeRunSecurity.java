package com.meetcode.evaluation.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.evaluation.controller.CodeRunController;
import com.meetcode.security.jwt.JwtSettings;
import com.meetcode.security.jwt.JwtVerification;
import com.meetcode.security.mvc.SecurityResponses;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
public class CodeRunSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain management(HttpSecurity http) throws Exception {
        stateless(http);
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/readiness",
                        "/actuator/health/liveness").permitAll()
                .anyRequest().denyAll()).build();
    }

    private static void stateless(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable).requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "evaluation", name = {"enabled", "preview-enabled"}, havingValue = "true")
    @EnableConfigurationProperties(JwtSettings.class)
    static class Enabled {
        @Bean
        @Order(0)
        SecurityFilterChain codeRuns(HttpSecurity http, JwtSettings settings, ObjectMapper mapper) throws Exception {
            var errors = new SecurityResponses(mapper);
            var decoder = JwtVerification.decoder(settings, Clock.systemUTC());
            var converter = new JwtAuthenticationConverter();
            converter.setJwtGrantedAuthoritiesConverter(jwt -> JwtVerification.roles(jwt).stream()
                    .<org.springframework.security.core.GrantedAuthority>map(SimpleGrantedAuthority::new).toList());
            stateless(http);
            http.securityMatcher(CodeRunController.PATH)
                    .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.POST, CodeRunController.PATH)
                            .hasAnyRole("USER", "ADMIN").anyRequest().denyAll())
                    .exceptionHandling(ex -> ex.authenticationEntryPoint((req, res, failure) ->
                                    errors.write(req, res, 401, "UNAUTHENTICATED", "Authentication required"))
                            .accessDeniedHandler((req, res, failure) ->
                                    errors.write(req, res, 403, "ACCESS_DENIED", "Access denied")))
                    .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(converter))
                            .authenticationEntryPoint((req, res, failure) ->
                                    errors.write(req, res, 401, "UNAUTHENTICATED", "Invalid access token")));
            return http.build();
        }
    }
}
