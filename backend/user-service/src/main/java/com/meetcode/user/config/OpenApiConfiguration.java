package com.meetcode.user.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.*;

@Configuration @Profile({"local", "test"})
public class OpenApiConfiguration {
    @Bean OpenAPI openAPI() {
        return new OpenAPI().info(new Info().title("MeetCode User Service").version("0.2.0")
                .description("RS256 bearer profiles and cookie-based refresh sessions. Auth mutation requests require an allowlisted Origin. No email verification or recovery yet."))
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
    @Bean OpenApiCustomizer authErrors() {
        return api -> api.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
            for (String status : java.util.List.of("400", "401", "403", "404", "409", "429", "500")) {
                operation.getResponses().addApiResponse(status,
                    new io.swagger.v3.oas.models.responses.ApiResponse().description("Standard MeetCode error envelope")
                        .content(new io.swagger.v3.oas.models.media.Content().addMediaType("application/json",
                            new io.swagger.v3.oas.models.media.MediaType().schema(
                                new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/AuthErrorEnvelope")))));
            }
        }));
    }
    @Bean OpenApiCustomizer errorSchema() {
        return api -> {
            var error = new io.swagger.v3.oas.models.media.ObjectSchema()
                    .addProperty("code", new io.swagger.v3.oas.models.media.StringSchema())
                    .addProperty("message", new io.swagger.v3.oas.models.media.StringSchema())
                    .addProperty("details", new io.swagger.v3.oas.models.media.ArraySchema().items(
                        new io.swagger.v3.oas.models.media.ObjectSchema()
                            .addProperty("field", new io.swagger.v3.oas.models.media.StringSchema())
                            .addProperty("message", new io.swagger.v3.oas.models.media.StringSchema())));
            api.getComponents().addSchemas("AuthErrorEnvelope", new io.swagger.v3.oas.models.media.ObjectSchema()
                    .addProperty("success", new io.swagger.v3.oas.models.media.BooleanSchema()._default(false))
                    .addProperty("error", error)
                    .addProperty("requestId", new io.swagger.v3.oas.models.media.StringSchema().format("uuid"))
                    .addProperty("timestamp", new io.swagger.v3.oas.models.media.StringSchema().format("date-time")));
        };
    }
}
