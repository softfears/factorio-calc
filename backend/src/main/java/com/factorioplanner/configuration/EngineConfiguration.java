package com.factorioplanner.configuration;

import com.factorioplanner.blueprint.BlueprintDecoder;
import com.factorioplanner.blueprint.BlueprintExporter;
import com.factorioplanner.blueprint.BlueprintImporter;
import com.factorioplanner.blueprint.BlueprintPress;
import com.factorioplanner.blueprint.BlueprintWriter;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.DesignedPace;
import com.factorioplanner.construction.FactoryBuilder;
import com.factorioplanner.construction.PlantBuilder;
import com.factorioplanner.factory.BeltChanger;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutBalancer;
import com.factorioplanner.factory.LayoutCompleter;
import com.factorioplanner.factory.LayoutGenerator;
import com.factorioplanner.factory.LayoutOptimizer;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.world.PowerSurvey;
import com.factorioplanner.world.WorldAssessor;
import com.factorioplanner.world.WorldPlan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Makes the framework-free engine available for injection. */
@Configuration
class EngineConfiguration {

    @Bean
    ProductionCalculator productionCalculator() {
        return new ProductionCalculator(new DesignedPace());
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
    LayoutBalancer layoutBalancer() {
        return new LayoutBalancer();
    }

    @Bean
    LayoutCompleter layoutCompleter(ProductionCalculator calculator, LayoutGenerator generator, LayoutBalancer balancer) {
        return new LayoutCompleter(calculator, generator, balancer);
    }

    @Bean
    LayoutOptimizer layoutOptimizer(LayoutBalancer balancer, LayoutCompleter completer) {
        return new LayoutOptimizer(balancer, completer);
    }

    @Bean
    BeltChanger beltChanger() {
        return new BeltChanger();
    }

    @Bean
    BlueprintDecoder blueprintDecoder() {
        return new BlueprintDecoder();
    }

    @Bean
    BlueprintImporter blueprintImporter(LayoutAnalyzer analyzer) {
        return new BlueprintImporter(analyzer);
    }

    @Bean
    BlueprintExporter blueprintExporter(LayoutAnalyzer analyzer, BlueprintDecoder decoder, BlueprintImporter importer) {
        return new BlueprintExporter(new FactoryBuilder(analyzer), new BlueprintWriter(), decoder, importer);
    }

    @Bean
    BlueprintPress blueprintPress(DatasetRegistry registry, BlueprintDecoder decoder, BlueprintExporter exporter) {
        return new BlueprintPress(registry, decoder, exporter);
    }

    @Bean
    PlantBuilder plantBuilder() {
        return new PlantBuilder();
    }

    @Bean
    PowerSurvey powerSurvey() {
        return new PowerSurvey();
    }

    @Bean
    WorldAssessor worldAssessor() {
        return new WorldAssessor();
    }

    @Bean
    WorldPlan worldPlan(BlueprintImporter importer) {
        return new WorldPlan(importer);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
