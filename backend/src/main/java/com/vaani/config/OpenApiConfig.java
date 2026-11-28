package com.vaani.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI vaaniOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("VAANI API")
                        .description("AI-powered voice and text business management API for local businesses")
                        .version("0.1.0"));
    }
}
