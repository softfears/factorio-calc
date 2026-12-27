package com.factorioplanner.configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class OpenApiConfiguration {

    @Bean
    OpenAPI plannerApi() {
        return new OpenAPI().info(new Info()
                .title("Factorio Factory Planner API")
                .version("v1")
                .description("Dane gry, obliczenia produkcji, układy fabryk i projekty. Błędy mają format RFC 9457 (application/problem+json)."));
    }
}
