package com.meetcode.gateway.config;

import java.net.URI;
import java.util.*;
import org.springframework.cloud.gateway.route.*;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import static org.springframework.cloud.gateway.support.RouteMetadataUtils.RESPONSE_TIMEOUT_ATTR;

@Configuration(proxyBeanMethods = false)
public class GatewayConfiguration {
    public static final String CODE_RUN_PATH = "/api/v1/code-runs";

    @Bean
    RouteLocator codeRunRoutes(RouteLocatorBuilder builder, Environment environment) {
        var routes = builder.routes();
        if (environment.getProperty("EVALUATION_PREVIEW_ROUTES_ENABLED", Boolean.class, false)) {
            routes.route("evaluation-code-run", route -> route.path(CODE_RUN_PATH).and().method(HttpMethod.POST)
                    .metadata(RESPONSE_TIMEOUT_ATTR, 90_000)
                    .uri(environment.getProperty("EVALUATION_SERVICE_URL", "http://127.0.0.1:8084")));
        }
        return routes.build();
    }
    @Bean @Profile({"local", "test"})
    RouteLocator diagnosticRoutes(RouteLocatorBuilder builder, Environment environment) {
        var routes = builder.routes();
        String[] keys = {"user", "problem", "submission", "battle", "recommendation"};
        int[] ports = {8081, 8082, 8083, 8085, 8086};
        for (int index = 0; index < keys.length; index++) {
            String key = keys[index];
            String uri = environment.getProperty(key.toUpperCase(Locale.ROOT) + "_SERVICE_URL",
                    "http://127.0.0.1:" + ports[index]);
            routes.route(key + "-diagnostic", predicate -> predicate
                    .path("/api/v1/system/" + key + "/ping").and().method("GET").uri(uri));
        }
        return routes.build();
    }
    @Bean
    RouteLocator userRoutes(RouteLocatorBuilder builder, Environment environment) {
        var routes = builder.routes();
        // Explicit opt-in while acceptance checks remain unexecuted. No catch-all is registered.
        if (environment.getProperty("AUTH_USER_ROUTES_ENABLED", Boolean.class, false)) {
            routes.route("user-phase02", predicate -> predicate.predicate(exchange ->
                    UserRoutePolicy.owns(exchange.getRequest().getMethod().name(),
                            exchange.getRequest().getPath().value()))
                    .uri(environment.getProperty("USER_SERVICE_URL", "http://127.0.0.1:8081")));
        }
        return routes.build();
    }
    @Bean
    RouteLocator problemRoutes(RouteLocatorBuilder builder,Environment environment) {
        var routes=builder.routes();
        if(environment.getProperty("PROBLEM_ROUTES_ENABLED",Boolean.class,false)) {
            routes.route("problem-phase03",predicate -> predicate.predicate(exchange ->
                    ProblemRoutePolicy.owns(exchange.getRequest().getMethod().name(),exchange.getRequest().getPath().value()))
                    .uri(environment.getProperty("PROBLEM_SERVICE_URL","http://127.0.0.1:8082")));
        }
        return routes.build();
    }

    @Bean
    RouteLocator submissionRoutes(RouteLocatorBuilder builder,Environment environment) {
        var routes=builder.routes();
        if(environment.getProperty("SUBMISSION_ROUTES_ENABLED",Boolean.class,false)) {
            routes.route("submission-phase04",predicate -> predicate.predicate(exchange -> SubmissionRoutePolicy.owns(
                    exchange.getRequest().getMethod().name(),exchange.getRequest().getPath().value()))
                    .uri(environment.getProperty("SUBMISSION_SERVICE_URL","http://127.0.0.1:8083")));
        }
        return routes.build();
    }

    @Bean
    RouteLocator battleRoutes(RouteLocatorBuilder builder, Environment environment) {
        var routes = builder.routes();
        if (environment.getProperty("BATTLE_ROUTES_ENABLED", Boolean.class, false)) {
            String upstream = environment.getProperty("BATTLE_SERVICE_URL", "http://127.0.0.1:8085");
            routes.route("battle-phase07", predicate -> predicate.predicate(exchange -> BattleRoutePolicy.owns(
                    exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value()))
                    .uri(upstream));
            if (environment.getProperty("BATTLE_REALTIME_ROUTES_ENABLED", Boolean.class, false)) {
                routes.route("battle-socket-ticket", predicate -> predicate.path(BattleRoutePolicy.SOCKET_TICKET)
                        .and().method("POST").uri(upstream));
                String scheme = switch (URI.create(upstream).getScheme()) {
                    case "http" -> "ws";
                    case "https" -> "wss";
                    default -> throw new IllegalArgumentException("Invalid Battle Service URL scheme");
                };
                routes.route("battle-socket", predicate -> predicate.path(BattleRoutePolicy.SOCKET).and().method("GET")
                        .and().header("Upgrade", "(?i)websocket")
                        .and().predicate(exchange -> BattleRoutePolicy.socketProtocols(exchange.getRequest().getHeaders()))
                        .uri(scheme + upstream.substring(upstream.indexOf(':'))));
            }
        }
        return routes.build();
    }

    @Bean RouteLocator recommendationRoutes(RouteLocatorBuilder builder, Environment environment) {
        var routes = builder.routes();
        if (environment.getProperty("RECOMMENDATION_ROUTES_ENABLED", Boolean.class, false)) {
            routes.route("recommendation-phase13", predicate -> predicate.predicate(exchange -> RecommendationRoutePolicy.owns(
                    exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value()))
                    .uri(environment.getProperty("RECOMMENDATION_SERVICE_URL", "http://127.0.0.1:8086")));
        }
        return routes.build();
    }
}
