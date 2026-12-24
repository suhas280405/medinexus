package com.mediway.backend.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode;

@Configuration
@EnableSpringDataWebSupport(pageSerializationMode = PageSerializationMode.VIA_DTO)
public class OpenApiConfig {
    @Bean
    public OpenAPI mediNexusOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("MediNexus Core API")
                        .version("v1")
                        .description("Modular Spring Boot API for identity, scheduling, clinical records, billing, and reporting. "
                                + "Browser clients authenticate via HttpOnly session cookies and X-CSRF-TOKEN headers."));
    }
}
