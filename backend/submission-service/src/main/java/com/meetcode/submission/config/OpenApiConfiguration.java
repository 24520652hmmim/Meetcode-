package com.meetcode.submission.config;
import org.springframework.context.annotation.*;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
@Configuration @Profile({"local","test"}) public class OpenApiConfiguration {
@Bean OpenAPI openAPI(){return new OpenAPI().info(new Info().title("MeetCode submission-service").version("0.1.0").description("Private asynchronous submissions: 202 is durable acceptance, not judgment. Source is owner-only and opt-in." )).components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT").description("RS256 access JWT; no ADMIN ownership bypass.")));}
}
