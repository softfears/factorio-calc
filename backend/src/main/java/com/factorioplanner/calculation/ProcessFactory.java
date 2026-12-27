package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Fuel;
import com.factorioplanner.production.MachinePerformance;
import com.factorioplanner.production.MachinePerformanceCalculator;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.SetupResolver;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Builds processes from recipes according to the plan's settings. */
public final class ProcessFactory {

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final SetupResolver setups;
    private final MachinePerformanceCalculator performance;

    public ProcessFactory(GameDataset dataset, ProductionPlan plan) {
        this.dataset = dataset;
        this.plan = plan;
        this.setups = new SetupResolver(dataset, plan);
        this.performance = new MachinePerformanceCalculator(dataset);
    }

    public Process create(Recipe recipe) {
        return recipe.machineless() ? withoutMachine(recipe) : withMachine(recipe, setups.resolve(recipe));
    }

    /** For a machine group whose equipment is set on the diagram. */
    public Process create(Recipe recipe, MachineSetup own) {
        return recipe.machineless() ? withoutMachine(recipe) : withMachine(recipe, setups.resolve(recipe, own));
    }

    private Process withoutMachine(Recipe recipe) {
        return new Process(recipe, null, inputs(recipe), outputs(recipe, 0), null, 0, null);
    }

    private Process withMachine(Recipe recipe, MachineSetup setup) {
        MachinePerformance result = performance.calculate(recipe, setup, plan.researchLevels());
        String fuelItem = null;
        double fuelPerCraft = 0;
        String burntResult = null;
        if (plan.includeFuel() && result.fuelJoulesPerCraft() > 0) {
            fuelItem = fuelFor(result.machine().energy().fuelCategories());
            if (fuelItem != null) {
                Fuel fuel = dataset.item(fuelItem).fuel();
                fuelPerCraft = result.fuelJoulesPerCraft() / fuel.energyJoules();
                burntResult = fuel.burntResult();
            }
        }
        return new Process(recipe, result, inputs(recipe), outputs(recipe, result.productivity()),
                fuelItem, fuelPerCraft, burntResult);
    }

    private String fuelFor(List<String> categories) {
        return categories.stream()
                .map(c -> plan.fuelChoices().getOrDefault(c, dataset.content().defaults().fuels().get(c)))
                .filter(Objects::nonNull).findFirst().orElse(null);
    }

    private static Map<String, Double> inputs(Recipe recipe) {
        Map<String, Double> inputs = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.ingredients()) {
            inputs.merge(ingredient.item(), ingredient.amount(), Double::sum);
        }
        return inputs;
    }

    private Map<String, Double> outputs(Recipe recipe, double productivity) {
        double yield = recipe.depletingYield() ? plan.resourceYieldPercent() / 100 : 1;
        Map<String, Double> outputs = new LinkedHashMap<>();
        for (Product product : recipe.products()) {
            outputs.merge(product.item(), product.amountWithProductivity(productivity) * yield, Double::sum);
        }
        return outputs;
    }
}
