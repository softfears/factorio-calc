package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/factory-layouts")
@Tag(name = "Układ fabryki", description = "Diagram fabryki i jego analiza")
class FactoryLayoutController {

    record AnalysisRequest(@NotNull @Valid ProductionPlan plan, @NotNull @Valid FactoryLayout layout) {
    }

    private final DatasetRegistry registry;
    private final ProductionCalculator calculator;
    private final LayoutGenerator generator;
    private final LayoutAnalyzer analyzer;

    FactoryLayoutController(
            DatasetRegistry registry, ProductionCalculator calculator, LayoutGenerator generator, LayoutAnalyzer analyzer) {
        this.registry = registry;
        this.calculator = calculator;
        this.generator = generator;
        this.analyzer = analyzer;
    }

    @PostMapping("/generate")
    @Operation(summary = "Tworzy diagram fabryki z planu produkcji",
            description = "CHAIN łączy maszyny bezpośrednio, MAIN_BUS prowadzi wspólne przedmioty magistralą.")
    FactoryLayout generate(
            @Valid @RequestBody ProductionPlan plan,
            @RequestParam(defaultValue = "CHAIN") LayoutArrangement arrangement) {
        GameDataset dataset = registry.get(plan.datasetId());
        CalculationResult result = calculator.calculate(dataset, plan);
        return generator.generate(dataset, plan, result, arrangement);
    }

    @PostMapping("/analyze")
    @Operation(summary = "Sprawdza, czy narysowana fabryka osiąga cele, i wskazuje wąskie gardła")
    LayoutAnalysis analyze(@Valid @RequestBody AnalysisRequest request) {
        return analyzer.analyze(registry.get(request.plan().datasetId()), request.plan(), request.layout());
    }
}
