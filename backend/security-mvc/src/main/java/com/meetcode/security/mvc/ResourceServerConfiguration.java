package com.meetcode.security.mvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.security.jwt.*;
import java.time.Clock;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@EnableConfigurationProperties(JwtSettings.class)
public class ResourceServerConfiguration {
    @Bean Clock authClock() { return Clock.systemUTC(); }
    @Bean JwtDecoder jwtDecoder(JwtSettings settings, Clock clock) {
        return JwtVerification.decoder(settings, clock);
    }
    @Bean SecurityResponses securityResponses(ObjectMapper mapper) { return new SecurityResponses(mapper); }
    @Bean JwtAuthenticationConverter jwtAuthenticationConverter() {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> JwtVerification.roles(jwt).stream()
                .map(org.springframework.security.core.authority.SimpleGrantedAuthority::new)
                .map(org.springframework.security.core.GrantedAuthority.class::cast).toList());
        return converter;
    }

    @Bean
    SecurityFilterChain resourceServerSecurity(HttpSecurity http, Environment environment,
            SecurityResponses errors, JwtAuthenticationConverter converter) throws Exception {
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        // This chain is bearer-only; no cookie authentication is accepted in these services.
        http.csrf(csrf -> csrf.disable());
        http.authorizeHttpRequests(auth -> {
            auth.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/liveness",
                    "/actuator/health/readiness").permitAll();
            if (local) auth.requestMatchers(HttpMethod.GET, "/api/v1/system/*/ping",
                    "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
            auth.anyRequest().denyAll();
        });
        http.exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, failure) ->
                        errors.write(request, response, 401, "UNAUTHENTICATED", "Authentication required"))
                .accessDeniedHandler((request, response, failure) ->
                        errors.write(request, response, 403, "ACCESS_DENIED", "Access denied")));
        http.oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                .authenticationEntryPoint((request, response, failure) ->
                        errors.write(request, response, 401, "UNAUTHENTICATED", "Invalid access token")));
        return http.build();
    }
}
