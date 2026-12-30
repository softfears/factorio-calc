package com.factorioplanner.factory;

import com.factorioplanner.common.Violation;
import com.factorioplanner.factory.FullLoadSolver.FullLoad;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.Bottleneck;
import com.factorioplanner.production.ProductionPlan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Makes a drawing consistent in one step: supplies missing ingredients, fits sizes to targets and locks, and then
 * adds machines and lines until everything placed can work without a break. Machines that the targets barely use are
 * the exception: they get four times what the targets need.
 *
 * <p>Balancing alone is not enough, because it rounds every stage up on its own. Four machines instead of 3.1 take
 * more than the machines before them were sized for.
 */
public final class LayoutOptimizer {

    private static final double NOTICEABLE = 1e-4;

    /** Each pass rounds up one more stage of the chain; a power plant needs a few more, because it feeds itself. */
    private static final int MAXIMUM_PASSES = 100;

    private final LayoutBalancer balancer;
    private final LayoutCompleter completer;

    public LayoutOptimizer(LayoutBalancer balancer, LayoutCompleter completer) {
        this.balancer = balancer;
        this.completer = completer;
    }

    public LayoutChange optimize(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        LayoutChange completed = completer.complete(dataset, plan, layout, Set.of(), true);
        LayoutChange balanced = balancer.balance(dataset, plan, completed.layout());

        FactoryLayout current = withoutLosses(layout, balanced);
        FullLoad load = null;
        for (int i = 0; i < MAXIMUM_PASSES; i++) {
            LayoutModel model = new LayoutModel(dataset, plan, current);
            load = new FullLoadSolver(model, LayoutBalancer.neededCrafts(model, current.nonstopPartsLine())).solve();
            FactoryLayout grown = LayoutBalancer.withPowerDemand(dataset, plan, grow(model, load, current));
            if (grown.equals(current)) {
                break;
            }
            current = grown;
        }
        return new LayoutChange(current, completed.addedNodeIds(), conflicts(dataset, plan, current, balanced.conflicts(), load));
    }

    /**
     * Machines that already stand in the game stay even if fewer would do, because pulling them down is only work. When not every
     * target can be reached, nothing at all gets smaller: the balance then favours some targets, and the others would lose what they had.
     */
    private static FactoryLayout withoutLosses(FactoryLayout drawn, LayoutChange balanced) {
        boolean isEverythingReached = balanced.conflicts().isEmpty();
        Map<String, LayoutNode> nodes = new HashMap<>();
        drawn.nodes().forEach(n -> nodes.put(n.id(), n));
        Map<String, Integer> lines = new HashMap<>();
        drawn.edges().forEach(e -> lines.put(e.id(), e.lines()));
        return new FactoryLayout(balanced.layout().nodes().stream().map(n -> {
            LayoutNode before = nodes.get(n.id());
            if (before == null) {
                return n;
            }
            if (n.machineCount() != null && before.machineCount() != null) {
                int built = before.builtCount() == null ? 0 : before.builtCount();
                int least = isEverythingReached ? Math.min(built, before.machineCount()) : before.machineCount();
                return least > n.machineCount() ? n.withMachineCount(least) : n;
            }
            return !isEverythingReached && n.lines() != null && before.lines() != null && before.lines() > n.lines() ? n.withLines(before.lines()) : n;
        }).toList(), balanced.layout().edges().stream()
                .map(e -> isEverythingReached ? e : e.withLines(Math.max(e.lines(), lines.getOrDefault(e.id(), 1)))).toList(),
                balanced.layout().groups());
    }

    private static FactoryLayout grow(LayoutModel model, FullLoad load, FactoryLayout layout) {
        return new FactoryLayout(
                layout.nodes().stream().map(n -> grow(model, load, n)).toList(),
                layout.edges().stream().map(e -> model.connections.stream().filter(c -> c.edge().id().equals(e.id())).findFirst()
                        .map(c -> e.withLines(Math.max(e.lines(),
                                FullLoadSolver.lines(load.flows().get(e.id()), e.lines(), c.capacity())))).orElse(e)).toList(),
                layout.groups());
    }

    private static LayoutNode grow(LayoutModel model, FullLoad load, LayoutNode node) {
        if (node.type() == NodeType.BUS) {
            int current = node.lines() == null ? 1 : node.lines();
            double through = model.connections.stream().filter(c -> c.edge().source().equals(node.id()))
                    .mapToDouble(c -> load.flows().get(c.edge().id())).sum();
            int needed = FullLoadSolver.lines(through, current, model.busCapacities.get(node.id()));
            return needed > current ? node.withLines(needed) : node;
        }
        if (node.type() != NodeType.MACHINES || node.machineCount() == null || node.lock() != null
                || model.processes.get(node.id()).performance() == null) {
            return node;
        }
        int needed = LayoutBalancer.machines(model, node.id(), load.crafts().get(node.id()));
        return needed > node.machineCount() ? node.withMachineCount(needed) : node;
    }

    /** One message per element. What balancing already reported explains more than the missing ingredient. */
    private static List<Violation> conflicts(
            GameDataset dataset, ProductionPlan plan, FactoryLayout layout, List<Violation> known, FullLoad load) {
        Map<String, List<String>> items = new LinkedHashMap<>();
        load.missing().forEach((need, share) -> {
            if (share > NOTICEABLE && known.stream().noneMatch(c -> c.path().equals(need.nodeId()))) {
                items.computeIfAbsent(need.nodeId(), k -> new ArrayList<>()).add(dataset.item(need.itemId()).name());
            }
        });
        Map<String, LayoutNode> nodes = new HashMap<>();
        layout.nodes().forEach(n -> nodes.put(n.id(), n));
        List<Violation> conflicts = new ArrayList<>(known);
        items.forEach((id, names) -> {
            LayoutNode node = nodes.get(id);
            String name = node.recipeId() == null ? dataset.item(node.itemId()).name() : dataset.recipe(node.recipeId()).name();
            conflicts.add(new Violation(id, name + ": przy pełnej pracy nadal zabraknie (" + String.join(", ", names)
                    + "). Odblokuj dostawcę albo zwiększ limit dostawy."));
        });
        if (conflicts.isEmpty()) {
            LayoutModel model = new LayoutModel(dataset, plan, layout);
            load.idle().forEach((id, share) -> {
                if (share > NOTICEABLE && !reachesTargets(model, id, load.work().get(id) * (1 - share))) {
                    conflicts.add(new Violation(id, dataset.recipe(nodes.get(id).recipeId()).name() + ": dostawcy staną, bo zostaje im "
                            + "produkt uboczny, którego nikt w całości nie odbiera. Podłącz dla niego odbiorcę lub kraking i sprawdź blokady."));
                }
            });
        }
        if (conflicts.isEmpty()) {
            // Supplies are enough, and still the factory may stand: a product without any connection fills its machines.
            for (Bottleneck limit : new LayoutAnalyzer().analyze(dataset, plan, layout).bottlenecks()) {
                if (limit.severity() == Bottleneck.Severity.CRITICAL) {
                    String advice = limit.type() == Bottleneck.Type.BLOCKED_OUTPUT ? " Podłącz odbiorcę, na przykład kraking, albo odbiór nadwyżki." : "";
                    conflicts.add(new Violation(limit.elementId(), limit.message() + advice));
                }
            }
        }
        return conflicts;
    }

    /** Machines that wait now and then are no problem as long as they deliver what was asked for. */
    private static boolean reachesTargets(LayoutModel model, String id, double made) {
        List<LayoutModel.Connection> outlets = model.connections.stream().filter(c -> c.edge().source().equals(id)).toList();
        return !outlets.isEmpty() && outlets.stream().allMatch(c -> {
            Double demanded = model.nodes.get(c.edge().target()).ratePerSecond();
            return demanded != null && model.processes.get(id).net(c.edge().itemId()) * made >= demanded * (1 - NOTICEABLE);
        });
    }
}
