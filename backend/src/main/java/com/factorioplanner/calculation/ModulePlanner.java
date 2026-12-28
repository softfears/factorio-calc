package com.factorioplanner.calculation;

import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Effect;
import com.factorioplanner.machine.EnergyType;
import com.factorioplanner.machine.Module;
import com.factorioplanner.production.MachinePerformance;
import com.factorioplanner.production.MachinePerformanceCalculator;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ModuleGoal;
import com.factorioplanner.production.ModuleSelection;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.SetupResolver;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Chooses modules for every production step whose modules the player has not set.
 *
 * <p>Productivity changes how much everything before the step has to make, so it is settled first. Only then is it
 * known how many machines a step needs, which decides between speed and efficiency.
 */
final class ModulePlanner {

    /** Productivity modules slow a machine down. Below this share of its speed they are mixed with speed modules. */
    private static final double SLOWEST = 0.4;

    /** Two choices with power closer than this are equal, and the one with fewer modules wins. */
    private static final double NEGLIGIBLE = 1e-9;

    private record Option(List<ModuleSelection> modules, int machines, double watts) {
        int size() {
            return modules.stream().mapToInt(ModuleSelection::count).sum();
        }
    }

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final SetupResolver resolver;
    private final MachinePerformanceCalculator performance;

    ModulePlanner(GameDataset dataset, ProductionPlan plan) {
        this.dataset = dataset;
        this.plan = plan;
        this.resolver = new SetupResolver(dataset, plan);
        this.performance = new MachinePerformanceCalculator(dataset);
    }

    /** The same plan with the chosen modules written down for each recipe. */
    ProductionPlan equip() {
        if (plan.modules() == null) {
            return plan;
        }
        Map<String, List<ModuleSelection>> productive = new HashMap<>();
        PowerPlanner.Outcome empty = new PowerPlanner(dataset, plan).solve();
        List<Process> open = open(empty);
        Set<String> last = lastProducts(empty);
        open.stream().filter(p -> wantsProductivity(p, last))
                .forEach(p -> productivity(p.recipe()).ifPresent(m -> productive.put(p.id(), m)));

        PowerPlanner.Outcome sized = productive.isEmpty() ? empty : new PowerPlanner(dataset, equipped(productive)).solve();
        Map<String, List<ModuleSelection>> chosen = new HashMap<>(productive);
        open(sized).stream().filter(p -> !productive.containsKey(p.id()))
                .forEach(p -> chosen.put(p.id(), speedOrEfficiency(p.recipe(), crafts(sized, p))));
        return equipped(chosen);
    }

    /** Working steps with free module slots that the player has left to the program. */
    private List<Process> open(PowerPlanner.Outcome outcome) {
        return outcome.rates().chain().processes().stream()
                .filter(p -> crafts(outcome, p) > 0 && p.performance() != null && p.performance().machine().moduleSlots() > 0)
                .filter(p -> !resolver.hasChosenModules(p.recipe())).toList();
    }

    private static double crafts(PowerPlanner.Outcome outcome, Process process) {
        return outcome.rates().rates().crafts().getOrDefault(process.id(), 0.0);
    }

    /** Goals of the factory and the packs for its laboratories: a saving there reaches the whole chain. */
    private Set<String> lastProducts(PowerPlanner.Outcome outcome) {
        Set<String> items = new HashSet<>();
        plan.targets().forEach(t -> items.add(t.itemId()));
        outcome.rates().chain().processes().stream()
                .filter(p -> p.recipe().kind() == RecipeKind.RESEARCH && crafts(outcome, p) > 0)
                .forEach(p -> items.addAll(p.inputs().keySet()));
        return items;
    }

    private boolean wantsProductivity(Process process, Set<String> lastProducts) {
        return switch (plan.modules().goal()) {
            case FEWER_RESOURCES -> true;
            case AUTO -> process.outputs().keySet().stream().anyMatch(lastProducts::contains);
            case FEWER_MACHINES, LESS_POWER -> false;
        };
    }

    private Optional<List<ModuleSelection>> productivity(Recipe recipe) {
        Optional<Module> productive = module(recipe, m -> m.effects().getOrDefault(Effect.PRODUCTIVITY, 0.0) > 0);
        if (productive.isEmpty()) {
            return Optional.empty();
        }
        Optional<Module> fast = module(recipe, ModulePlanner::isFast);
        int slots = slots(recipe);
        List<ModuleSelection> best = null;
        double bonus = result(recipe, List.of()).productivity();
        for (int count = 1; count <= slots; count++) {
            List<ModuleSelection> modules = mix(productive, count, fast, slots - count);
            MachinePerformance result = result(recipe, modules);
            if (1 + result.speedBonus() >= SLOWEST - NEGLIGIBLE && result.productivity() > bonus + NEGLIGIBLE) {
                best = modules;
                bonus = result.productivity();
            }
        }
        return Optional.ofNullable(best);
    }

    /** Fewest machines first, then least power, then fewest modules. */
    private List<ModuleSelection> speedOrEfficiency(Recipe recipe, double crafts) {
        Optional<Module> saving = module(recipe, m -> m.effects().getOrDefault(Effect.CONSUMPTION, 0.0) < 0);
        // Drills are many and each stands on its own piece of ore, so saved power and pollution matter more than their number.
        boolean onlySaves = plan.modules().goal() == ModuleGoal.LESS_POWER
                || plan.modules().goal() == ModuleGoal.AUTO && recipe.kind().isExtraction();
        Optional<Module> fast = onlySaves ? Optional.empty() : module(recipe, ModulePlanner::isFast);
        int slots = slots(recipe);
        List<Option> options = new ArrayList<>();
        for (int speeds = 0; speeds <= (fast.isEmpty() ? 0 : slots); speeds++) {
            for (int savings = 0; savings <= (saving.isEmpty() ? 0 : slots - speeds); savings++) {
                options.add(option(recipe, mix(fast, speeds, saving, savings), crafts));
            }
        }
        int fewest = options.stream().mapToInt(Option::machines).min().orElseThrow();
        List<Option> small = options.stream().filter(o -> o.machines() == fewest).toList();
        double least = small.stream().mapToDouble(Option::watts).min().orElseThrow();
        return small.stream().filter(o -> o.watts() <= least * (1 + NEGLIGIBLE))
                .min(Comparator.comparingInt(Option::size)).orElseThrow().modules();
    }

    private Option option(Recipe recipe, List<ModuleSelection> modules, double crafts) {
        MachinePerformance result = result(recipe, modules);
        double required = crafts / result.craftsPerSecond();
        int built = WholeUnits.toBuild(required);
        double drain = result.energyType() == EnergyType.ELECTRIC ? built * result.drainWatts() : 0;
        return new Option(modules, built, required * result.activeWatts() + drain);
    }

    private static boolean isFast(Module module) {
        return module.effects().getOrDefault(Effect.SPEED, 0.0) > 0;
    }

    /** The best module of the kind that the player has and that works here. */
    private Optional<Module> module(Recipe recipe, Predicate<Module> kind) {
        return dataset.content().modules().stream()
                .filter(m -> m.tier() <= plan.modules().tier() && kind.test(m) && resolver.accepts(recipe, m.id()))
                .max(Comparator.comparingInt(Module::tier));
    }

    private int slots(Recipe recipe) {
        return dataset.machine(resolver.resolve(recipe).machineId()).moduleSlots();
    }

    private MachinePerformance result(Recipe recipe, List<ModuleSelection> modules) {
        return performance.calculate(recipe, resolver.resolve(recipe, withModules(recipe.id(), modules)), plan.researchLevels());
    }

    private static List<ModuleSelection> mix(Optional<Module> first, int firsts, Optional<Module> second, int seconds) {
        List<ModuleSelection> modules = new ArrayList<>();
        first.filter(m -> firsts > 0).ifPresent(m -> modules.add(new ModuleSelection(m.id(), null, firsts)));
        second.filter(m -> seconds > 0).ifPresent(m -> modules.add(new ModuleSelection(m.id(), null, seconds)));
        return modules;
    }

    private MachineSetup withModules(String recipeId, List<ModuleSelection> modules) {
        MachineSetup own = plan.recipeSetups().getOrDefault(recipeId, MachineSetup.EMPTY);
        return new MachineSetup(own.machineId(), own.qualityId(), modules, own.beacons());
    }

    private ProductionPlan equipped(Map<String, List<ModuleSelection>> chosen) {
        Map<String, MachineSetup> setups = new HashMap<>(plan.recipeSetups());
        chosen.forEach((recipeId, modules) -> setups.put(recipeId, withModules(recipeId, modules)));
        return plan.withRecipeSetups(setups);
    }
}
