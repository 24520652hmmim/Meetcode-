package com.meetcode.user.config;

import com.meetcode.security.jwt.JwtVerification;
import com.meetcode.security.mvc.SecurityResponses;
import com.meetcode.user.security.*;
import java.util.List;
import org.springframework.context.annotation.*;
import org.springframework.core.env.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.*;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.*;

@Configuration(proxyBeanMethods = false) @EnableMethodSecurity
public class UserSecurityConfiguration {
    private static final String USER_ID = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final String USER_PATH = "/api/v1/users/{userId:" + USER_ID + "}";
    @Bean CorsConfigurationSource userCors(AuthSettings settings) {
        var config = new CorsConfiguration();
        config.setAllowedOrigins(settings.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PATCH", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-ID"));
        config.setExposedHeaders(List.of("X-Request-ID", "Retry-After"));
        config.setAllowCredentials(true); config.setMaxAge(600L);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", config);
        return source;
    }
    @Bean SecurityFilterChain userSecurity(HttpSecurity http, Environment environment,
            AuthSettings settings, AuthRateLimiter limiter, SecurityResponses errors,
            CorsConfigurationSource userCors) throws Exception {
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> JwtVerification.roles(jwt).stream()
                .map(org.springframework.security.core.authority.SimpleGrantedAuthority::new)
                .map(org.springframework.security.core.GrantedAuthority.class::cast).toList());
        var bearer = new DefaultBearerTokenResolver();
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.requestCache(cache -> cache.disable());
        http.cors(cors -> cors.configurationSource(userCors));
        // Cookie mutation routes use strict mandatory Origin checks below, including login/register.
        // All other authenticated routes accept bearer tokens only, never the refresh cookie.
        http.csrf(csrf -> csrf.disable());
        http.addFilterBefore(new AuthMutationFilter(settings, limiter, errors), org.springframework.web.filter.CorsFilter.class);
        http.authorizeHttpRequests(auth -> {
            auth.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
                    "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll();
            auth.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/liveness",
                    "/actuator/health/readiness").permitAll();
            if (local) auth.requestMatchers(HttpMethod.GET, "/api/v1/system/user/ping",
                    "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
            auth.requestMatchers(HttpMethod.GET, "/api/v1/users/me", "/api/v1/leaderboard", "/api/v1/users/me/ranking")
                    .hasAnyRole("USER", "ADMIN");
            auth.requestMatchers(HttpMethod.PATCH, "/api/v1/users/me").hasAnyRole("USER", "ADMIN");
            var paths = PathPatternRequestMatcher.withDefaults();
            auth.requestMatchers(paths.matcher(HttpMethod.GET, USER_PATH),
                    paths.matcher(HttpMethod.GET, USER_PATH + "/rating-history"))
                    .hasAnyRole("USER", "ADMIN");
            auth.anyRequest().denyAll();
        });
        http.exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, failure) -> errors.write(req, res, 401, "UNAUTHENTICATED", "Authentication required"))
                .accessDeniedHandler((req, res, failure) -> errors.write(req, res, 403, "ACCESS_DENIED", "Access denied")));
        http.oauth2ResourceServer(oauth -> oauth
                .bearerTokenResolver(request -> isAuthMutation(request.getMethod(), request.getRequestURI())
                        ? null : bearer.resolve(request))
                .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                .authenticationEntryPoint((req, res, failure) -> errors.write(req, res, 401, "UNAUTHENTICATED", "Invalid access token")));
        return http.build();
    }
    public static boolean isAuthMutation(String method, String path) {
        return "POST".equals(method) && java.util.Set.of("/api/v1/auth/register", "/api/v1/auth/login",
                "/api/v1/auth/refresh", "/api/v1/auth/logout").contains(path);
    }
}
