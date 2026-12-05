package com.meetcode.recommendation.config;
import org.springframework.context.annotation.*;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
@Configuration @Profile({"local","test"}) public class OpenApiConfiguration {
@Bean OpenAPI openAPI(){return new OpenAPI().info(new Info().title("MeetCode recommendation-service").version("0.1.0").description("Phase 01 diagnostics only; pagination: page >= 0, size 1..100. JWT implementation is deferred." )).components(new Components().addSecuritySchemes("futureBearer",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT").description("Reserved for a later phase; not required by diagnostics.")));}
}
