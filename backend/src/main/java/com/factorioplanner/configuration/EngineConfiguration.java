package com.factorioplanner.configuration;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Makes the framework-free engine available for injection. */
@Configuration
class EngineConfiguration {

    @Bean
    ProductionCalculator productionCalculator() {
        return new ProductionCalculator();
    }

    @Bean
    LayoutGenerator layoutGenerator() {
        return new LayoutGenerator();
    }

    @Bean
    LayoutAnalyzer layoutAnalyzer() {
        return new LayoutAnalyzer();
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
