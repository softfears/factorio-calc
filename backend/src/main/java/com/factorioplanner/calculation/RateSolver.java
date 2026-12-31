package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.power.NuclearRecycling;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds how often every process has to run.
 *
 * <p>For each item: produced + imported - consumed >= demanded. Solving all items together, instead of walking a
 * tree, gives exact results for shared intermediates, by-products and loops such as Kovarex enrichment.
 */
public final class RateSolver {

    /**
     * @param crafts  crafts per second by recipe id
     * @param imports units per second taken from outside
     */
    public record Rates(Map<String, Double> crafts, Map<String, Double> imports) {
    }

    /** @param brokenLoops loops that cannot sustain themselves, each with the item to deliver from outside */
    public record Outcome(ProductionChain chain, Rates rates, List<BrokenLoop> brokenLoops) {
    }

    public record BrokenLoop(CycleDetector.Loop loop, String importedItem) {
    }

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final ProcessFactory factory;
    private final Map<String, Double> demand = new LinkedHashMap<>();

    public RateSolver(GameDataset dataset, ProductionPlan plan, ProcessFactory factory) {
        this.dataset = dataset;
        this.plan = plan;
        this.factory = factory;
        plan.targets().forEach(t -> demand.merge(t.itemId(), t.perSecond(), Double::sum));
    }

    public Outcome solve() {
        Set<String> imports = new LinkedHashSet<>();
        List<BrokenLoop> broken = new ArrayList<>();
        while (true) {
            ProductionChain chain = new ChainBuilder(dataset, plan, factory).build(imports);
            List<String> items = new ArrayList<>(allItems(chain));
            Model model = new Model(chain, items);
            LinearSolution solution = new DualSimplexSolver().solve(model.program);
            if (solution.feasible()) {
                return new Outcome(chain, model.rates(solution), broken);
            }
            // Each pass imports one more item, so the number of passes is bounded by the number of items.
            BrokenLoop loop = findBrokenLoop(chain, solution.conflictingRows().stream().map(items::get).toList());
            imports.add(loop.importedItem());
            broken.add(loop);
        }
    }

    private static Set<String> allItems(ProductionChain chain) {
        Set<String> items = new LinkedHashSet<>(chain.items());
        chain.processes().forEach(p -> items.addAll(p.items()));
        return items;
    }

    private BrokenLoop findBrokenLoop(ProductionChain chain, List<String> conflicting) {
        Comparator<String> deepestLast = Comparator
                .comparing((String i) -> !demand.containsKey(i))
                .thenComparing(i -> chain.depth().getOrDefault(i, 0));
        return CycleDetector.find(chain.processes()).stream()
                .flatMap(loop -> loop.items().stream().filter(conflicting::contains)
                        .filter(i -> !chain.raw().contains(i)).map(i -> new BrokenLoop(loop, i)))
                .max(Comparator.comparing(BrokenLoop::importedItem, deepestLast))
                .orElseThrow(() -> new IllegalStateException("Unmet demand outside of a cycle: " + conflicting));
    }

    private final class Model {
        private final LinearProgram program = new LinearProgram();
        private final Map<String, Integer> processVariables = new LinkedHashMap<>();
        private final Map<String, Integer> importVariables = new LinkedHashMap<>();

        Model(ProductionChain chain, List<String> items) {
            ResourceCost cost = new ResourceCost(dataset);
            Map<String, Map<Integer, Double>> rows = new HashMap<>();
            items.forEach(i -> rows.put(i, new HashMap<>()));
            for (Process process : chain.processes()) {
                int variable = program.addVariable(cost.ofCraft(process));
                processVariables.put(process.id(), variable);
                for (String item : process.items()) {
                    double net = process.net(item);
                    if (net != 0) {
                        rows.get(item).put(variable, net);
                    }
                }
            }
            for (String item : chain.raw()) {
                int variable = program.addVariable(cost.ofImport(item));
                importVariables.put(item, variable);
                rows.get(item).put(variable, 1.0);
            }
            items.forEach(i -> program.addAtLeast(rows.get(i), demand.getOrDefault(i, 0.0)));
            if (NuclearRecycling.enabled(dataset, plan) && processVariables.containsKey(NuclearRecycling.BURN)
                    && processVariables.containsKey(NuclearRecycling.REPROCESS) && !chain.raw().contains(NuclearRecycling.spentItem(dataset))) {
                // In addition to ordinary material balance, prohibit an uncollected spent-cell surplus.
                Map<Integer, Double> reverse = new HashMap<>(rows.get(NuclearRecycling.spentItem(dataset)));
                reverse.replaceAll((variable, net) -> -net);
                program.addAtLeast(reverse, 0);
                // Keep the mapping of diagnostic rows to items correct for a broken loop.
                items.add(NuclearRecycling.spentItem(dataset));
            }
        }

        Rates rates(LinearSolution solution) {
            Map<String, Double> crafts = new LinkedHashMap<>();
            processVariables.forEach((id, v) -> crafts.put(id, solution.values()[v]));
            Map<String, Double> imports = new LinkedHashMap<>();
            importVariables.forEach((id, v) -> imports.put(id, solution.values()[v]));
            return new Rates(crafts, imports);
        }
    }
}
