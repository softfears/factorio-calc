package com.factorioplanner.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Allows a frontend served from another origin. Behind the bundled proxy no CORS is needed. */
@Configuration
class WebConfiguration implements WebMvcConfigurer {

    private final String[] allowedOrigins;

    WebConfiguration(@Value("${planner.cors.allowed-origins}") String[] allowedOrigins) {
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins.length > 0) {
            registry.addMapping("/api/**").allowedOrigins(allowedOrigins)
                    .allowedMethods("GET", "POST", "PUT", "DELETE").exposedHeaders("Content-Disposition");
        }
    }
}
