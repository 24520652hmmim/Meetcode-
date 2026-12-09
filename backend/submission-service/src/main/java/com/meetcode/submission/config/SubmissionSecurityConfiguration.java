package com.meetcode.submission.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.security.jwt.*;
import com.meetcode.security.mvc.SecurityResponses;
import com.meetcode.submission.security.*;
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
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

@Configuration(proxyBeanMethods=false) @EnableMethodSecurity
@EnableConfigurationProperties({JwtSettings.class,SubmissionSettings.class,QueueReliabilitySettings.class})
public class SubmissionSecurityConfiguration {
    @Bean Clock authClock() { return Clock.systemUTC(); }
    @Bean JwtDecoder jwtDecoder(JwtSettings settings,Clock clock) { return JwtVerification.decoder(settings,clock); }
    @Bean SecurityResponses securityResponses(ObjectMapper mapper) { return new SecurityResponses(mapper); }
    private void base(HttpSecurity http,SecurityResponses errors) throws Exception {
        http.csrf(csrf -> csrf.disable()).requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex.authenticationEntryPoint((req,res,failure) -> errors.write(req,res,401,"UNAUTHENTICATED","Authentication required"))
                    .accessDeniedHandler((req,res,failure) -> errors.write(req,res,403,"ACCESS_DENIED","Access denied")));
    }
    @Bean @Order(0)
    SecurityFilterChain machineSecurity(HttpSecurity http,SubmissionSettings settings,SecurityResponses errors,Environment environment) throws Exception {
        http.securityMatcher("/internal/**");base(http,errors);boolean local=environment.acceptsProfiles(Profiles.of("local","test"));
        if(!local) http.requiresChannel(channel -> channel.anyRequest().requiresSecure());
        http.addFilterBefore(new EvaluationMachineFilter(settings,errors,!local,environment.getProperty("SUBMISSION_BATTLE_CALLER_TOKEN_HASH","")),AnonymousAuthenticationFilter.class);
        http.authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.GET,"/internal/v1/submissions/*/execution-data").hasAuthority("SERVICE_evaluation")
                .requestMatchers(HttpMethod.GET,"/internal/v1/battle-submissions/*","/internal/v1/battle-submissions/battles/*").hasAuthority("SERVICE_battle").anyRequest().denyAll());
        return http.build();
    }
    @Bean @Order(1)
    SecurityFilterChain publicSecurity(HttpSecurity http,SubmissionSettings settings,SecurityResponses errors,Environment environment) throws Exception {
        base(http,errors);boolean local=environment.acceptsProfiles(Profiles.of("local","test"));
        var converter=new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> JwtVerification.roles(jwt).stream()
                .map(org.springframework.security.core.authority.SimpleGrantedAuthority::new).map(org.springframework.security.core.GrantedAuthority.class::cast).toList());
        http.authorizeHttpRequests(auth -> {
            auth.requestMatchers(HttpMethod.GET,"/actuator/health","/actuator/health/liveness","/actuator/health/readiness","/actuator/health/delivery").permitAll();
            if(local) auth.requestMatchers(HttpMethod.GET,"/api/v1/system/submission/ping","/v3/api-docs/**","/swagger-ui/**","/swagger-ui.html").permitAll();
            if(local) auth.requestMatchers(HttpMethod.POST,"/ops/v1/evaluation/*/attempts/*/replay").hasRole("ADMIN");
            auth.requestMatchers(HttpMethod.POST,"/api/v1/submissions").hasAnyRole("USER","ADMIN");
            auth.requestMatchers(HttpMethod.GET,"/api/v1/submissions/*","/api/v1/users/me/submissions","/api/v1/problems/*/submissions").hasAnyRole("USER","ADMIN");
            auth.anyRequest().denyAll();
        });
        http.oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                .authenticationEntryPoint((req,res,failure) -> errors.write(req,res,401,"UNAUTHENTICATED","Invalid access token")));
        http.addFilterAfter(new SubmissionBodyFilter(settings,errors),AuthorizationFilter.class);
        return http.build();
    }
}
