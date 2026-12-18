package com.meetcode.gateway.security;
import com.meetcode.gateway.config.BattleRoutePolicy;
import com.meetcode.gateway.config.GatewayConfiguration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meetcode.common.*;
import com.meetcode.gateway.config.UserRoutePolicy;
import com.meetcode.gateway.config.ProblemRoutePolicy;
import com.meetcode.gateway.config.SubmissionRoutePolicy;
import com.meetcode.gateway.config.RecommendationRoutePolicy;
import com.meetcode.security.jwt.*;
import java.time.Clock;
import java.util.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.*;
import org.springframework.http.*;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.*;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.*;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Configuration(proxyBeanMethods = false) @EnableWebFluxSecurity
@EnableConfigurationProperties(JwtSettings.class)
public class GatewaySecurityConfiguration {
    @Bean Clock authClock() { return Clock.systemUTC(); }
    @Bean ReactiveJwtDecoder reactiveJwtDecoder(JwtSettings settings, Clock clock) {
        var decoder = NimbusReactiveJwtDecoder.withPublicKey(TrustedKeys.publicKey(settings.publicKeyFile()))
                .signatureAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(JwtVerification.validators(settings, clock));
        return decoder;
    }
    @Bean CorsConfigurationSource gatewayCors(Environment environment) {
        String configured = environment.getRequiredProperty("AUTH_ALLOWED_ORIGINS");
        List<String> origins = Arrays.stream(configured.split(",", -1)).map(String::strip).toList();
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        if (origins.stream().anyMatch(origin -> !validOrigin(origin, local))) {
            throw new IllegalStateException("Exact trusted auth origins are required");
        }
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-ID", "If-Match", "Idempotency-Key"));
        cors.setExposedHeaders(List.of("X-Request-ID", "Retry-After", "Location"));
        cors.setAllowCredentials(false); cors.setMaxAge(600L);
        var authCors = new CorsConfiguration(cors);
        authCors.setAllowedMethods(List.of("POST", "OPTIONS"));
        authCors.setAllowCredentials(true);
        return exchange -> {
            String path = exchange.getRequest().getPath().value();
            if (UserRoutePolicy.authMutation("POST", path)) return authCors;
            return path.startsWith("/api/v1/") ? cors : null;
        };
    }

    private static boolean validOrigin(String origin, boolean local) {
        try {
            var uri = java.net.URI.create(origin);
            return uri.getHost() != null && uri.getRawUserInfo() == null && uri.getRawPath().isEmpty()
                    && uri.getRawQuery() == null && uri.getRawFragment() == null
                    && ("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()));
        } catch (IllegalArgumentException malformed) { return false; }
    }
    private Mono<Void> error(ServerWebExchange exchange, ObjectMapper mapper, int status, String code) {
        UUID id = (UUID) exchange.getAttributes().computeIfAbsent(CorrelationIds.HEADER,
                ignored -> CorrelationIds.resolve(null));
        exchange.getResponse().setStatusCode(HttpStatusCode.valueOf(status));
        if (status == 401) exchange.getResponse().getHeaders().set("WWW-Authenticate", "Bearer");
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set(CorrelationIds.HEADER, id.toString());
        exchange.getResponse().getHeaders().setCacheControl("no-store");
        try {
            byte[] bytes = mapper.writeValueAsBytes(ApiResponse.failure(code,
                    status == 401 ? "Authentication required" : "Access denied", List.of(), id));
            return exchange.getResponse().writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(bytes)));
        } catch (java.io.IOException failure) { return Mono.error(failure); }
    }
    @Bean
    SecurityWebFilterChain gatewaySecurity(ServerHttpSecurity http, Environment environment,
            ObjectMapper mapper, CorsConfigurationSource gatewayCors) {
        boolean local = environment.acceptsProfiles(Profiles.of("local", "test"));
        boolean routesEnabled = environment.getProperty("AUTH_USER_ROUTES_ENABLED", Boolean.class, false);
        ServerWebExchangeMatcher publicAuth = exchange -> routesEnabled
                && UserRoutePolicy.authMutation(exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value())
                ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        ServerWebExchangeMatcher protectedUser = exchange -> routesEnabled
                && UserRoutePolicy.protectedUser(exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value())
                ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        boolean problemEnabled=environment.getProperty("PROBLEM_ROUTES_ENABLED",Boolean.class,false);
        ServerWebExchangeMatcher problemPublic=exchange -> problemEnabled && ProblemRoutePolicy.publicRead(exchange.getRequest().getMethod().name(),exchange.getRequest().getPath().value())
                ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        ServerWebExchangeMatcher problemAdmin=exchange -> problemEnabled && ProblemRoutePolicy.admin(exchange.getRequest().getMethod().name(),exchange.getRequest().getPath().value())
                ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        boolean submissionEnabled=environment.getProperty("SUBMISSION_ROUTES_ENABLED",Boolean.class,false);
        ServerWebExchangeMatcher submissionProtected=exchange -> submissionEnabled && SubmissionRoutePolicy.owns(exchange.getRequest().getMethod().name(),exchange.getRequest().getPath().value())
                ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        boolean battleEnabled = environment.getProperty("BATTLE_ROUTES_ENABLED", Boolean.class, false);
        boolean recommendationEnabled = environment.getProperty("RECOMMENDATION_ROUTES_ENABLED", Boolean.class, false);
        ServerWebExchangeMatcher recommendationProtected = exchange -> recommendationEnabled && RecommendationRoutePolicy.owns(
                exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value())
                ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        boolean battleRealtime = battleEnabled && environment.getProperty("BATTLE_REALTIME_ROUTES_ENABLED", Boolean.class, false);
        ServerWebExchangeMatcher battleProtected = exchange -> battleEnabled && BattleRoutePolicy.owns(
                exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value())
                ? ServerWebExchangeMatcher.MatchResult.match() : ServerWebExchangeMatcher.MatchResult.notMatch();
        var roles = new JwtAuthenticationConverter();
        roles.setJwtGrantedAuthoritiesConverter(jwt -> JwtVerification.roles(jwt).stream()
                .map(SimpleGrantedAuthority::new).map(org.springframework.security.core.GrantedAuthority.class::cast).toList());
        var bearer = new ServerBearerTokenAuthenticationConverter();
        http.securityContextRepository(NoOpServerSecurityContextRepository.getInstance());
        // Strict Origin guard in AuthOriginFilter replaces token-CSRF for the four cookie mutation endpoints.
        // Protected API reads/patches are bearer-only and do not accept refresh-cookie authentication.
        http.csrf(ServerHttpSecurity.CsrfSpec::disable);
        http.httpBasic(ServerHttpSecurity.HttpBasicSpec::disable);
        http.formLogin(ServerHttpSecurity.FormLoginSpec::disable);
        http.cors(cors -> cors.configurationSource(gatewayCors));
        http.authorizeExchange(auth -> {
            auth.pathMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness").permitAll();
            if (local) auth.pathMatchers(HttpMethod.GET, "/api/v1/system/user/ping", "/api/v1/system/problem/ping",
                    "/api/v1/system/submission/ping", "/api/v1/system/battle/ping", "/api/v1/system/recommendation/ping").permitAll();
            auth.matchers(submissionProtected).hasAnyRole("USER","ADMIN");
            if (environment.getProperty("EVALUATION_PREVIEW_ROUTES_ENABLED", Boolean.class, false)) {
                auth.pathMatchers(HttpMethod.POST, GatewayConfiguration.CODE_RUN_PATH).hasAnyRole("USER", "ADMIN");
            }
            auth.matchers(battleProtected).hasAnyRole("USER", "ADMIN");
            auth.matchers(recommendationProtected).hasAnyRole("USER", "ADMIN");
            if (battleRealtime) {
                auth.pathMatchers(HttpMethod.POST, BattleRoutePolicy.SOCKET_TICKET).hasAnyRole("USER", "ADMIN");
                auth.pathMatchers(HttpMethod.GET, BattleRoutePolicy.SOCKET).permitAll();
            }
            auth.matchers(problemPublic).permitAll();
            auth.matchers(problemAdmin).hasRole("ADMIN");
            auth.matchers(publicAuth).permitAll();
            auth.matchers(protectedUser).hasAnyRole("USER", "ADMIN");
            auth.anyExchange().denyAll();
        });
        http.exceptionHandling(ex -> ex.authenticationEntryPoint((exchange, failure) -> error(exchange, mapper, 401, "UNAUTHENTICATED"))
                .accessDeniedHandler((exchange, failure) -> error(exchange, mapper, 403, "ACCESS_DENIED")));
        http.oauth2ResourceServer(oauth -> oauth
                .bearerTokenConverter(exchange -> UserRoutePolicy.authMutation(exchange.getRequest().getMethod().name(),
                        exchange.getRequest().getPath().value()) ? Mono.empty() : bearer.convert(exchange))
                .jwt(jwt -> jwt.jwtAuthenticationConverter(new ReactiveJwtAuthenticationConverterAdapter(roles)))
                .authenticationEntryPoint((exchange, failure) -> error(exchange, mapper, 401, "UNAUTHENTICATED")));
        return http.build();
    }
}
