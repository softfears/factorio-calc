package com.factorioplanner.calculation;

import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.power.NuclearModules;
import com.factorioplanner.power.NuclearRecycling;
import com.factorioplanner.power.ReactorGrid;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RateUnit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sizes the power plant together with the factory. The plant's own drills, pumps and centrifuges need power too, and
 * reactors work better in a larger group, so the calculation is repeated until neither number changes.
 */
final class PowerPlanner {

    /** Every round adds only what the previous addition needs itself, so sound plants settle after a few rounds. */
    private static final int MAXIMUM_ROUNDS = 40;
    private static final double SETTLED = 1e-6;

    /**
     * @param plan        the plan with electricity among its goals
     * @param reactors    size of the reactor group by machine id
     * @param isSustained whether the plant makes more than it uses itself
     */
    record Outcome(ProductionPlan plan, RateSolver.Outcome rates, Map<String, Integer> reactors, boolean isSustained) {
    }

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final StepAssembler assembler;
    /** Reactors that a group needs because a smaller one was too small. Without it the search could go back and forth between two sizes. */
    private final Map<String, Integer> fewest = new HashMap<>();

    PowerPlanner(GameDataset dataset, ProductionPlan plan) {
        this.dataset = dataset;
        this.plan = plan;
        this.assembler = new StepAssembler(dataset, new LogisticsCalculator(dataset, plan.logistics()));
    }

    Outcome solve() {
        Map<String, Integer> reactors = Map.of();
        double extra = plan.power() == null ? 0 : plan.power().extraMegawatts();
        double demand = extra;
        for (int round = 1; ; round++) {
            ProductionPlan asked = withElectricity(demand);
            RateSolver.Outcome rates = new RateSolver(dataset, asked, new ProcessFactory(dataset, asked, reactors)).solve();
            ProductionPlan reserved = withFuelReserve(asked, rates, demand);
            if (reserved != asked) {
                asked = reserved;
                rates = new RateSolver(dataset, asked, new ProcessFactory(dataset, asked, reactors)).solve();
            }
            Map<String, Integer> grouped = group(rates, reactors);
            double needed = plan.power() != null && plan.power().coverFactory()
                    ? extra + peakWatts(asked, rates, grouped) / PowerSource.WATTS_PER_UNIT : extra;
            boolean isSettled = Math.abs(needed - demand) <= SETTLED * Math.max(1, needed) && grouped.equals(reactors);
            if (isSettled || round == MAXIMUM_ROUNDS) {
                return new Outcome(asked, rates, grouped, isSettled);
            }
            demand = needed;
            reactors = grouped;
        }
    }

    private ProductionPlan withElectricity(double megawatts) {
        if (megawatts <= 0) {
            return plan;
        }
        List<ProductionTarget> goals = new ArrayList<>(plan.targets().stream()
                .filter(t -> !t.itemId().equals(PowerSource.ELECTRICITY)).toList());
        double asked = plan.targets().stream().filter(t -> t.itemId().equals(PowerSource.ELECTRICITY))
                .mapToDouble(ProductionTarget::perSecond).sum();
        goals.add(new ProductionTarget(PowerSource.ELECTRICITY, asked + megawatts, RateUnit.PER_SECOND));
        return plan.forGoals(goals, plan.importedItems());
    }

    /** The burn recipe is an average rate; physical modules can burn a full cell in every reactor at once. */
    private ProductionPlan withFuelReserve(ProductionPlan asked, RateSolver.Outcome rates, double megawatts) {
        if (megawatts <= 0 || plan.power() == null || !plan.power().sourceId().equals("nuclear")
                || plan.targets().stream().anyMatch(t -> t.itemId().equals("uranium-fuel-cell"))
                || !dataset.findRecipe("burn:uranium-fuel-cell").isPresent()) return asked;
        double burn = running(rates).stream().filter(p -> p.recipe().id().equals("burn:uranium-fuel-cell"))
                .mapToDouble(p -> rates.rates().crafts().get(p.id())).sum();
        if (burn <= 0) return asked;
        double required = NuclearModules.of(dataset, plan.power().groupedReactors())
                .fullFuelPerSecond(megawatts * PowerSource.WATTS_PER_UNIT);
        double reserve = required - burn;
        if (reserve <= SETTLED) return asked;
        List<ProductionTarget> goals = new ArrayList<>(asked.targets());
        goals.add(new ProductionTarget("uranium-fuel-cell", reserve, RateUnit.PER_SECOND));
        return asked.forGoals(goals, asked.importedItems());
    }

    private Map<String, Integer> group(RateSolver.Outcome rates, Map<String, Integer> current) {
        Set<String> kinds = new HashSet<>();
        running(rates).stream().map(p -> p.recipe().neighbourBonusFrom()).filter(m -> m != null).forEach(kinds::add);
        if (plan.power() != null && !plan.power().groupedReactors()) {
            return Map.of();
        }
        Map<String, Integer> reactors = new HashMap<>();
        for (Process process : running(rates)) {
            if (process.performance() != null && kinds.contains(process.performance().machine().id())) {
                String machine = process.performance().machine().id();
                int size = current.getOrDefault(machine, 1);
                double required = required(process, rates);
                if (WholeUnits.toBuild(required) > size) {
                    fewest.merge(machine, size + 1, Math::max);
                }
                double separate = required * (1 + ReactorGrid.bonus(size));
                reactors.put(machine, Math.max(ReactorGrid.smallestFor(separate), fewest.getOrDefault(machine, 1)));
            }
        }
        return reactors;
    }

    private double peakWatts(ProductionPlan sized, RateSolver.Outcome rates, Map<String, Integer> reactors) {
        return running(rates).stream().filter(p -> p.performance() != null)
                .mapToDouble(p -> assembler.power(p, required(p, rates),
                        Math.max(StepAssembler.built(p, required(p, rates), reactors),
                                NuclearRecycling.minimumMachines(dataset, sized, p))).peakWithInserters()).sum();
    }

    private static double required(Process process, RateSolver.Outcome rates) {
        return rates.rates().crafts().get(process.id()) / process.performance().craftsPerSecond();
    }

    private static List<Process> running(RateSolver.Outcome rates) {
        return rates.chain().processes().stream().filter(p -> rates.rates().crafts().get(p.id()) > 0).toList();
    }
}
