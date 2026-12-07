package br.ufpi.multaja.util;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared OpenAPI definition for the three MVC services (title = service name, Bearer JWT applied globally).
 * The single server URL is relative ("/"): Swagger UI resolves it against the origin that served the document,
 * which is the API Gateway, so "Try it out" always goes through the gateway and never to a service port.
 * Picked up by {@code scanBasePackages = "br.ufpi.multaja"} in all three services; the gateway never loads it.
 */
@Configuration
@ConditionalOnClass(name = "io.swagger.v3.oas.models.OpenAPI")
public class OpenApiConfig {

    @Bean
    OpenAPI multajaOpenApi(@Value("${spring.application.name}") String app) {
        return new OpenAPI()
                .info(new Info().title(app).version("0.0.1").description(
                        "MultaJá — chamadas passam pelo API Gateway. Faça login em POST /api/auth/login e use o token em Authorize."))
                .servers(java.util.List.of(new Server().url("/").description("API Gateway")))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
