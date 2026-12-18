package com.meetcode.battle.config;
import org.springframework.context.annotation.*;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
@Configuration @Profile({"local","test"}) public class OpenApiConfiguration {
@Bean OpenAPI openAPI(){return new OpenAPI().info(new Info().title("MeetCode battle-service").version("0.1.0").description("Private rooms, matchmaking and participant-scoped battle history. Pagination starts at page 0 with size 1..100.")).components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));}
}
