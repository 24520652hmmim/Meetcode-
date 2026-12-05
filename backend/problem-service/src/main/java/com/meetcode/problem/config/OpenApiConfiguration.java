package com.meetcode.problem.config;
import org.springframework.context.annotation.*;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
@Configuration @Profile({"local","test"}) public class OpenApiConfiguration {
@Bean OpenAPI openAPI(){return new OpenAPI().info(new Info().title("MeetCode problem-service").version("0.1.0").description("Published catalog, ADMIN draft authoring, immutable snapshots. Internal machine contracts are documented separately." )).components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT").description("RS256 access JWT; ADMIN required for authoring.")));}
}
