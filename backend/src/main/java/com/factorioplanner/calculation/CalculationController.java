package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.production.ProductionPlan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/calculations")
@Tag(name = "Obliczenia", description = "Silnik obliczeniowy produkcji")
class CalculationController {

    private final DatasetRegistry registry;
    private final ProductionCalculator calculator;

    CalculationController(DatasetRegistry registry, ProductionCalculator calculator) {
        this.registry = registry;
        this.calculator = calculator;
    }

    @PostMapping
    @Operation(summary = "Oblicza kompletny łańcuch produkcji",
            description = "Wszystkie wartości w odpowiedzi są podane na sekundę, a moc w watach.")
    CalculationResult calculate(@Valid @RequestBody ProductionPlan plan) {
        return calculator.calculate(registry.get(plan.datasetId()), plan);
    }
}
