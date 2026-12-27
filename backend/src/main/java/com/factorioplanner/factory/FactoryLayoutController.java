package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.Lists;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/factory-layouts")
@Tag(name = "Układ fabryki", description = "Diagram fabryki i jego analiza")
class FactoryLayoutController {

    record AnalysisRequest(@NotNull @Valid ProductionPlan plan, @NotNull @Valid FactoryLayout layout) {
    }

    /**
     * @param nodeIds elements whose missing inputs are to be supplied; empty means all
     * @param reuse   whether to take items from elements that already make them
     */
    record CompletionRequest(
            @NotNull @Valid ProductionPlan plan, @NotNull @Valid FactoryLayout layout,
            @Size(max = 1000) List<String> nodeIds, boolean reuse) {
    }

    /** @param plan the plan before the change of belts */
    record BeltRequest(@NotNull @Valid ProductionPlan plan, @NotNull @Valid FactoryLayout layout, @NotBlank String beltId) {
    }

    private final DatasetRegistry registry;
    private final ProductionCalculator calculator;
    private final LayoutGenerator generator;
    private final LayoutAnalyzer analyzer;
    private final LayoutBalancer balancer;
    private final LayoutCompleter completer;
    private final LayoutOptimizer optimizer;
    private final BeltChanger beltChanger;

    FactoryLayoutController(
            DatasetRegistry registry, ProductionCalculator calculator, LayoutGenerator generator, LayoutAnalyzer analyzer,
            LayoutBalancer balancer, LayoutCompleter completer, LayoutOptimizer optimizer, BeltChanger beltChanger) {
        this.registry = registry;
        this.calculator = calculator;
        this.generator = generator;
        this.analyzer = analyzer;
        this.balancer = balancer;
        this.completer = completer;
        this.optimizer = optimizer;
        this.beltChanger = beltChanger;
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

    @PostMapping("/balance")
    @Operation(summary = "Dopasowuje liczbę maszyn i linii do zablokowanych wartości i celów")
    LayoutChange balance(@Valid @RequestBody AnalysisRequest request) {
        return balancer.balance(registry.get(request.plan().datasetId()), request.plan(), request.layout());
    }

    @PostMapping("/complete")
    @Operation(summary = "Dobudowuje produkcję brakujących składników aż do surowców")
    LayoutChange complete(@Valid @RequestBody CompletionRequest request) {
        return completer.complete(registry.get(request.plan().datasetId()), request.plan(), request.layout(),
                Set.copyOf(Lists.copyOrEmpty(request.nodeIds())), request.reuse());
    }

    @PostMapping("/optimize")
    @Operation(summary = "Dokłada maszyny, linie i brakujące składniki, aż wszystko może pracować bez przerwy")
    LayoutChange optimize(@Valid @RequestBody AnalysisRequest request) {
        return optimizer.optimize(registry.get(request.plan().datasetId()), request.plan(), request.layout());
    }

    @PostMapping("/belts")
    @Operation(summary = "Zmienia rodzaj wszystkich taśm i na nowo liczy taśmy równoległe")
    FactoryLayout changeBelts(@Valid @RequestBody BeltRequest request) {
        return beltChanger.change(registry.get(request.plan().datasetId()), request.plan(), request.layout(), request.beltId());
    }
}
