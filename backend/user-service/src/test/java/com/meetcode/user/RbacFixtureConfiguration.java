package com.meetcode.user;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.bind.annotation.*;
import com.meetcode.security.mvc.SecurityResponses;

@TestConfiguration(proxyBeanMethods = false)
public class RbacFixtureConfiguration {
    @Bean @Order(0)
    SecurityFilterChain fixtureSecurity(HttpSecurity http, SecurityResponses errors) throws Exception {
        http.securityMatcher("/test/security/**").csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter())))
                .exceptionHandling(ex -> ex
                    .authenticationEntryPoint((req,res,failure) -> errors.write(req,res,401,"UNAUTHENTICATED","Authentication required"))
                    .accessDeniedHandler((req,res,failure) -> errors.write(req,res,403,"ACCESS_DENIED","Access denied")));
        return http.build();
    }
    private org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter converter() {
        var converter = new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> com.meetcode.security.jwt.JwtVerification.roles(jwt).stream()
                .map(org.springframework.security.core.authority.SimpleGrantedAuthority::new)
                .map(org.springframework.security.core.GrantedAuthority.class::cast).toList());
        return converter;
    }
    @Bean AdminFixture adminFixture() { return new AdminFixture(); }
    @RestController
    public static class AdminFixture {
        @GetMapping("/test/security/admin") @PreAuthorize("hasRole('ADMIN')")
        public String admin() { return "synthetic-admin-fixture"; }
    }
}
