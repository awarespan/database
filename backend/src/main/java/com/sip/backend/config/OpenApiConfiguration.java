package com.sip.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfiguration {

    @Bean
    public OpenAPI awareSpanOpenApi() {
        Components components = new Components()
                .addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT"))
                .addSecuritySchemes("nodeProvisioningToken", new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("X-Node-Provisioning-Token"))
                .addSecuritySchemes("nodeId", new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("X-Node-Id"))
                .addSecuritySchemes("deviceSecret", new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("X-Device-Secret"))
                .addSecuritySchemes("nodeToken", new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("X-Node-Token"));

        return new OpenAPI()
                .info(new Info()
                        .title("AWARESPAN Backend API")
                        .version("0.1.0")
                        .description("Machine-readable contract generated from Spring Boot controllers and DTOs. "
                                + "The backend is authoritative for persisted data and lifecycle validation. "
                                + "Protected endpoints use bearer JWT; first-time node enrollment uses a short-lived "
                                + "installation-bound provisioning token, and routine node telemetry uses per-node credentials."))
                .components(components);
    }
}
