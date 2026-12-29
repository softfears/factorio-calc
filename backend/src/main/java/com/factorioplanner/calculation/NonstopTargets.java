package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RateUnit;
import com.factorioplanner.production.RecipeSelector;
import com.factorioplanner.production.SetupResolver;
import com.factorioplanner.recipe.Recipe;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Raises amounts to what whole machines make. A plan for 5 belts a minute has one machine that stands still most of the time,
 * because everything before it is made for 5 as well. Here the chain before it is made for a machine that never waits.
 *
 * <p>Parts take many ingredients in half a second, more than inserters bring to a good machine. A slower one then makes about as
 * many parts and does not stand still between them.
 */
final class NonstopTargets {

    /** A part can go into another part, so raising one changes what is left of the other. Chains of parts are short. */
    private static final int MOST_PASSES = 50;
    private static final double SETTLED = 1e-9;
    private static final double ROUNDING = 1e-6;
    /** A machine that is this busy is not worth replacing. */
    private static final double BUSY = 0.98;
    /** Part of the output that a machine without breaks may cost. */
    private static final double LEAST_OUTPUT = 0.8;
    /** Inserters are a little faster than planned here. Other parts would then take all of a part, and its chest would stay empty. */
    private static final double TAKEN = 1.1;

    private final GameDataset dataset;
    private ProductionPlan plan;
    private final MachinePace pace;
    /** Units per second of one machine by item. */
    private final Map<String, Double> machineRates = new HashMap<>();

    NonstopTargets(GameDataset dataset, ProductionPlan plan, MachinePace pace) {
        this.dataset = dataset;
        this.plan = plan;
        this.pace = pace;
    }

    ProductionPlan raise() {
        if (plan.targets().stream().noneMatch(ProductionTarget::isNonstop)) {
            return plan;
        }
        plan = plan.withRecipeSetups(withSlowerMachines());
        List<ProductionTarget> targets = plan.targets();
        for (int pass = 0; pass < MOST_PASSES; pass++) {
            ProductionPlan current = plan.withTargets(targets);
            RateSolver.Outcome outcome = new RateSolver(dataset, current, new ProcessFactory(dataset, current)).solve();
            List<ProductionTarget> raised = plan.targets().stream().map(t -> t.isNonstop() ? raise(t, outcome) : t).toList();
            if (isSame(targets, raised)) {
                break;
            }
            targets = raised;
        }
        return plan.withTargets(targets);
    }

    private Map<String, MachineSetup> withSlowerMachines() {
        Map<String, MachineSetup> setups = new HashMap<>(plan.recipeSetups());
        SetupResolver resolver = new SetupResolver(dataset, plan);
        RecipeSelector place = new RecipeSelector(dataset, plan);
        ProcessFactory processes = new ProcessFactory(dataset, plan);
        for (ProductionTarget target : plan.targets()) {
            String recipeId = target.isNonstop() ? place.recipeFor(target.itemId(), true) : null;
            Recipe recipe = recipeId == null ? null : dataset.recipe(recipeId);
            // What the player has set for this very recipe stays, and so do machines with modules.
            if (recipe == null || recipe.machineless() || setups.containsKey(recipe.id()) || !resolver.resolve(recipe).modules().isEmpty()) {
                continue;
            }
            Process usual = processes.create(recipe);
            double share = pace.share(dataset, plan, usual);
            double output = share * usual.performance().craftsPerSecond();
            if (share >= BUSY) {
                continue;
            }
            double busiest = share;
            for (Machine machine : dataset.machinesFor(recipe)) {
                MachineSetup setup = new MachineSetup(machine.id(), null, null, null);
                if (!place.worksHere(machine) || !machine.energy().fuelCategories().isEmpty() || !resolver.resolve(recipe, setup).modules().isEmpty()) {
                    continue;
                }
                Process slower = processes.create(recipe, setup, 0);
                double busy = pace.share(dataset, plan, slower);
                if (busy > busiest + ROUNDING && busy * slower.performance().craftsPerSecond() >= output * LEAST_OUTPUT
                        && slower.performance().craftsPerSecond() < usual.performance().craftsPerSecond()) {
                    busiest = busy;
                    setups.put(recipe.id(), setup);
                }
            }
        }
        return setups;
    }

    /** @param least the target as the player asked for it */
    private ProductionTarget raise(ProductionTarget least, RateSolver.Outcome outcome) {
        String item = least.itemId();
        Map<String, Double> crafts = outcome.rates().crafts();
        List<Process> makers = outcome.chain().processes().stream().filter(p -> crafts.get(p.id()) > 0 && p.net(item) > 0).toList();
        if (makers.size() != 1 || makers.getFirst().performance() == null) {
            return least;
        }
        Process maker = makers.getFirst();
        double single = machineRates.computeIfAbsent(item, i -> maker.net(i) * maker.performance().craftsPerSecond() * pace.share(dataset, plan, maker));
        double used = outcome.chain().processes().stream().filter(p -> p.net(item) < 0).mapToDouble(p -> -p.net(item) * crafts.get(p.id())).sum();
        double machines = Math.max(1, Math.ceil((used * TAKEN + least.perSecond()) / single - ROUNDING));
        return new ProductionTarget(item, Math.max(least.perSecond(), machines * single - used), RateUnit.PER_SECOND, least.stock(), true);
    }

    private static boolean isSame(List<ProductionTarget> before, List<ProductionTarget> after) {
        for (int i = 0; i < before.size(); i++) {
            if (!Objects.equals(before.get(i).itemId(), after.get(i).itemId())
                    || Math.abs(before.get(i).perSecond() - after.get(i).perSecond()) > SETTLED * Math.max(1, after.get(i).perSecond())) {
                return false;
            }
        }
        return true;
    }
}
