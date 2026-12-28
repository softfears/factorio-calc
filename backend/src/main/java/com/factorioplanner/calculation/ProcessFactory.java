package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Fuel;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.Daylight;
import com.factorioplanner.power.ReactorGrid;
import com.factorioplanner.production.MachinePerformance;
import com.factorioplanner.production.MachinePerformanceCalculator;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.SetupResolver;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Builds processes from recipes according to the plan's settings. */
public final class ProcessFactory {

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final SetupResolver setups;
    private final MachinePerformanceCalculator performance;
    private final Map<String, Integer> reactors;

    public ProcessFactory(GameDataset dataset, ProductionPlan plan) {
        this(dataset, plan, Map.of());
    }

    /** @param reactors size of the reactor group by machine id; a missing one stands alone */
    ProcessFactory(GameDataset dataset, ProductionPlan plan, Map<String, Integer> reactors) {
        this.reactors = reactors;
        this.dataset = dataset;
        this.plan = plan;
        this.setups = new SetupResolver(dataset, plan);
        this.performance = new MachinePerformanceCalculator(dataset);
    }

    public Process create(Recipe recipe) {
        String reactor = recipe.neighbourBonusFrom();
        double bonus = reactor == null ? 0 : ReactorGrid.bonus(reactors.getOrDefault(reactor, 1));
        return recipe.machineless() ? withoutMachine(recipe) : withMachine(recipe, setups.resolve(recipe), bonus);
    }

    /**
     * For a machine group on the diagram.
     *
     * @param own            equipment set there, or {@code null}
     * @param neighbourBonus average number of neighbours of the reactors that the recipe depends on
     */
    public Process create(Recipe recipe, MachineSetup own, double neighbourBonus) {
        return recipe.machineless() ? withoutMachine(recipe)
                : withMachine(recipe, own == null ? setups.resolve(recipe) : setups.resolve(recipe, own), neighbourBonus);
    }

    private Process withoutMachine(Recipe recipe) {
        return new Process(recipe, null, inputs(recipe, 0, 1), outputs(recipe, 0, 0), null, 0, null);
    }

    private Process withMachine(Recipe recipe, MachineSetup setup, double neighbourBonus) {
        MachinePerformance result = performance.calculate(recipe, setup, plan.researchLevels());
        String fuelItem = null;
        double fuelPerCraft = 0;
        String burntResult = null;
        if (plan.includeFuel() && result.fuelJoulesPerCraft() > 0) {
            fuelItem = fuelFor(recipe, result.machine().energy().fuelCategories());
            if (fuelItem != null) {
                Fuel fuel = dataset.item(fuelItem).fuel();
                fuelPerCraft = result.fuelJoulesPerCraft() / fuel.energyJoules();
                burntResult = fuel.burntResult();
            }
        }
        return new Process(recipe, result, inputs(recipe, neighbourBonus, result.machine().ingredientShare()),
                recipe.countsUsedPacks() ? usedPacks(recipe, result.machine().ingredientShare())
                        : outputs(recipe, result.productivity(), neighbourBonus),
                fuelItem, fuelPerCraft, burntResult);
    }

    private String fuelFor(Recipe recipe, List<String> categories) {
        boolean isPowerPlant = recipe.kind() == RecipeKind.BOILING || recipe.kind() == RecipeKind.HEATING;
        if (isPowerPlant && plan.power() != null && plan.power().fuelItemId() != null) {
            return plan.power().fuelItemId();
        }
        Map<String, String> local = dataset.findPlanet(plan.planetId()).map(Planet::fuels).orElse(Map.of());
        return categories.stream()
                .map(c -> plan.fuelChoices().getOrDefault(c, local.getOrDefault(c, dataset.content().defaults().fuels().get(c))))
                .filter(Objects::nonNull).findFirst().orElse(null);
    }

    /**
     * Hotter plasma: generators keep their power and take less of it.
     *
     * @param usedUp part of the ingredients that the machine really takes
     */
    private Map<String, Double> inputs(Recipe recipe, double neighbourBonus, double usedUp) {
        double share = recipe.kind() == RecipeKind.GENERATING ? usedUp / (1 + neighbourBonus) : usedUp;
        Map<String, Double> inputs = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.ingredients()) {
            inputs.merge(ingredient.item(), ingredient.amount() * share, Double::sum);
        }
        return inputs;
    }

    private static Map<String, Double> usedPacks(Recipe recipe, double usedUp) {
        return recipe.products().stream().collect(Collectors.toMap(Product::item, p -> p.amount() * usedUp));
    }

    private Map<String, Double> outputs(Recipe recipe, double productivity, double neighbourBonus) {
        double yield = recipe.depletingYield() ? plan.resourceYieldPercent() / 100 : 1;
        Map<String, Double> outputs = new LinkedHashMap<>();
        for (Product product : recipe.products()) {
            boolean isEnergy = dataset.item(product.item()).isEnergy();
            double factor = switch (recipe.kind()) {
                case SOLAR -> Daylight.solarShare(dataset.planetOrHome(plan.planetId()));
                case BURNING -> isEnergy ? 1 + neighbourBonus : 1;
                case GENERATING -> isEnergy ? 1 : 1 / (1 + neighbourBonus);
                default -> yield;
            };
            outputs.merge(product.item(), product.amountWithProductivity(productivity) * factor, Double::sum);
        }
        return outputs;
    }
}
