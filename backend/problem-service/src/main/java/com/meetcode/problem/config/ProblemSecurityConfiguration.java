package com.meetcode.problem.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.problem.security.*;
import com.meetcode.security.jwt.*;
import com.meetcode.security.mvc.SecurityResponses;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

@Configuration(proxyBeanMethods=false) @EnableMethodSecurity
@EnableConfigurationProperties({JwtSettings.class,ProblemSettings.class,InternalSettings.class})
public class ProblemSecurityConfiguration {
    @Bean Clock authClock() { return Clock.systemUTC(); }
    @Bean JwtDecoder jwtDecoder(JwtSettings settings,Clock clock) { return JwtVerification.decoder(settings,clock); }
    @Bean SecurityResponses securityResponses(ObjectMapper mapper) { return new SecurityResponses(mapper); }
    private void errors(HttpSecurity http,SecurityResponses errors) throws Exception {
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable()).requestCache(cache -> cache.disable())
                .exceptionHandling(ex -> ex.authenticationEntryPoint((req,res,failure) -> errors.write(req,res,401,"UNAUTHENTICATED","Authentication required"))
                    .accessDeniedHandler((req,res,failure) -> errors.write(req,res,403,"ACCESS_DENIED","Access denied")));
    }
    @Bean @Order(0)
    SecurityFilterChain internalSecurity(HttpSecurity http,InternalSettings settings,SecurityResponses errors,Environment environment) throws Exception {
        http.securityMatcher("/internal/**"); errors(http,errors);
        // Non-local callers must use TLS. Network allowlisting is an explicit deployment prerequisite.
        if(!environment.acceptsProfiles(Profiles.of("local","test"))) http.requiresChannel(channel -> channel.anyRequest().requiresSecure());
        http.addFilterBefore(new MachineAuthenticationFilter(settings,errors,!environment.acceptsProfiles(Profiles.of("local","test"))),AnonymousAuthenticationFilter.class);
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET,"/internal/v1/problems/*/submission-metadata").hasAuthority("SERVICE_submission")
                .requestMatchers(HttpMethod.GET,"/internal/v1/problems/*/evaluation-data",
                        "/internal/v1/problems/*/versions/*/test-cases/*/input",
                        "/internal/v1/problems/*/versions/*/test-cases/*/output").hasAuthority("SERVICE_evaluation")
                .requestMatchers(HttpMethod.POST,"/internal/v1/problems/recommendation-candidates",
                        "/internal/v1/problems/recommendation-candidates/validate").hasAuthority("SERVICE_recommendation")
                .anyRequest().denyAll());
        return http.build();
    }
    @Bean @Order(1)
    SecurityFilterChain publicSecurity(HttpSecurity http,SecurityResponses errors,Environment environment) throws Exception {
        errors(http,errors);
        boolean local=environment.acceptsProfiles(Profiles.of("local","test"));
        var converter=new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> JwtVerification.roles(jwt).stream()
                .map(org.springframework.security.core.authority.SimpleGrantedAuthority::new)
                .map(org.springframework.security.core.GrantedAuthority.class::cast).toList());
        http.authorizeHttpRequests(auth -> {
            auth.requestMatchers(HttpMethod.GET,"/actuator/health","/actuator/health/liveness","/actuator/health/readiness","/actuator/health/cache").permitAll();
            if(local) auth.requestMatchers(HttpMethod.GET,"/api/v1/system/problem/ping","/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html").permitAll();
            auth.requestMatchers(HttpMethod.GET,"/api/v1/problems","/api/v1/problems/*","/api/v1/problems/*/examples","/api/v1/problems/*/templates/*","/api/v1/skills").permitAll();
            auth.requestMatchers(HttpMethod.POST,"/api/v1/problems","/api/v1/problems/*/publish","/api/v1/problems/*/test-cases","/api/v1/admin/skills").hasRole("ADMIN");
            auth.requestMatchers(HttpMethod.PATCH,"/api/v1/problems/*","/api/v1/admin/skills/*").hasRole("ADMIN");
            auth.requestMatchers(HttpMethod.DELETE,"/api/v1/problems/*","/api/v1/problems/*/test-cases/*","/api/v1/admin/skills/*").hasRole("ADMIN");
            auth.requestMatchers(HttpMethod.GET,"/api/v1/admin/problems","/api/v1/admin/problems/*","/api/v1/admin/skills").hasRole("ADMIN");
            auth.anyRequest().denyAll();
        });
        http.oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                .authenticationEntryPoint((req,res,failure) -> errors.write(req,res,401,"UNAUTHENTICATED","Invalid access token")));
        return http.build();
    }
}
