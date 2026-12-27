package com.factorioplanner;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FactoryPlannerApplication {

    public static void main(String[] args) {
        SpringApplication.run(FactoryPlannerApplication.class, args);
    }
}
