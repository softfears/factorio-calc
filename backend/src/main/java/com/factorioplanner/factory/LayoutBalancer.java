package com.factorioplanner.factory;

import com.factorioplanner.calculation.StepAssembler;
import com.factorioplanner.common.Violation;
import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.factory.LayoutModel.Connection;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.power.ReactorGrid;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Changes the numbers of machines and lines so that everything drawn fits the locked values and targets. Each
 * connected part of the drawing is balanced on its own, so a second design beside the first one stays as it is.
 */
public final class LayoutBalancer {

    private static final double NOTICEABLE = 1e-4;
    private static final double ROUNDING = 1e-9;

    /** The power plant feeds its own machines and reactors help each other, so one pass changes the input of the next. */
    private static final int MAXIMUM_PASSES = 10;

    public LayoutChange balance(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        new PlanValidator(dataset).validate(plan);
        LayoutChange change = pass(dataset, plan, layout);
        for (int i = 1; i < MAXIMUM_PASSES; i++) {
            LayoutChange next = pass(dataset, plan, withPowerDemand(dataset, plan, change.layout()));
            if (next.layout().equals(change.layout())) {
                return next;
            }
            change = next;
        }
        return change;
    }

    /**
     * Asks the drawn power plants for what the drawn machines draw at most. Several factories with their own plants
     * share the demand in proportion to what each plant was drawn for.
     */
    static FactoryLayout withPowerDemand(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        if (plan.power() == null || !plan.power().coverFactory()) {
            return layout;
        }
        LayoutModel model = new LayoutModel(dataset, plan, layout);
        StepAssembler assembler = new StepAssembler(dataset, new LogisticsCalculator(dataset, plan.logistics()));
        double watts = model.processes.entrySet().stream().filter(e -> e.getValue().performance() != null).mapToDouble(e -> {
            Integer count = model.nodes.get(e.getKey()).machineCount();
            int built = count == null ? 0 : count;
            return assembler.power(e.getValue(), built, built).peakWithInserters();
        }).sum();
        double megawatts = watts / PowerSource.WATTS_PER_UNIT + plan.power().extraMegawatts();
        double drawn = layout.nodes().stream().filter(LayoutBalancer::isPowerDemand).mapToDouble(LayoutNode::ratePerSecond).sum();
        double change = megawatts / drawn;
        // Rounding noise would look like another change and keep the passes going.
        if (drawn == 0 || megawatts <= 0 || Math.abs(change - 1) < ROUNDING) {
            return layout;
        }
        return new FactoryLayout(layout.nodes().stream()
                .map(n -> isPowerDemand(n) && n.lock() == null ? n.withRate(n.ratePerSecond() * change) : n)
                .toList(), layout.edges(), layout.groups());
    }

    /** The generated element, also after its factory was added next to another one and got a prefix. */
    private static boolean isPowerDemand(LayoutNode node) {
        return node.type() == NodeType.SINK && node.ratePerSecond() != null
                && (node.id().equals(LayoutGenerator.POWER_DEMAND) || node.id().endsWith("/" + LayoutGenerator.POWER_DEMAND));
    }

    /** How fast machines have to work for the targets. Those with a lock and those without any target are left out, as are the given ones. */
    static Map<String, Double> neededCrafts(LayoutModel model, Set<String> nonstop) {
        Map<String, Double> needed = new HashMap<>();
        for (Set<String> part : parts(model)) {
            BalanceSolver solver = new BalanceSolver(model, part);
            boolean hasTarget = part.stream().map(model.nodes::get).anyMatch(n -> n.type() == NodeType.SINK && n.ratePerSecond() != null);
            if (hasTarget && part.stream().noneMatch(nonstop::contains)) {
                solver.solve().crafts().forEach((id, crafts) -> {
                    if (model.nodes.get(id).lock() == null && Double.isFinite(model.capacity(id))) {
                        needed.put(id, crafts);
                    }
                });
            }
        }
        return needed;
    }

    private static LayoutChange pass(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        LayoutModel model = new LayoutModel(dataset, plan, layout);
        Map<String, Integer> machines = new HashMap<>();
        Map<String, Integer> lines = new HashMap<>();
        List<Violation> conflicts = new ArrayList<>();
        for (Set<String> part : parts(model)) {
            BalanceSolver solver = new BalanceSolver(model, part);
            if (!solver.hasAnchor()) {
                continue;
            }
            BalanceSolver.Balance balance = solver.solve();
            for (String id : part) {
                size(model, id, balance, machines, lines);
            }
            solver.connections().forEach(c -> lines.put(c.edge().id(),
                    atLeastOne(balance.flows().get(c.edge().id()) * c.edge().lines() / c.capacity())));
            balance.missed().forEach((id, share) -> {
                if (share > NOTICEABLE) {
                    conflicts.add(new Violation(id, conflict(dataset, model.nodes.get(id))));
                }
            });
        }
        return new LayoutChange(new FactoryLayout(
                layout.nodes().stream().map(n -> resized(n, machines, lines)).toList(),
                layout.edges().stream().map(e -> lines.containsKey(e.id()) ? e.withLines(lines.get(e.id())) : e).toList(),
                layout.groups()), List.of(), conflicts);
    }

    private static void size(LayoutModel model, String id, BalanceSolver.Balance balance,
                             Map<String, Integer> machines, Map<String, Integer> lines) {
        LayoutNode node = model.nodes.get(id);
        if (node.type() == NodeType.BUS) {
            int current = node.lines() == null ? 1 : node.lines();
            double flow = balance.through().get(id);
            lines.put(id, atLeastOne(flow * current / model.busCapacities.get(id)));
        } else if (node.type() == NodeType.MACHINES && model.processes.get(id).performance() != null) {
            boolean keepsCount = node.lock() != null && !node.lock().keepsStream();
            if (!keepsCount) {
                double crafts = node.lock() != null ? model.intendedCrafts(id) : balance.crafts().get(id);
                machines.put(id, machines(model, id, crafts));
            }
        }
    }

    /** Fewest machines of an element that reach the given craft rate. */
    static int machines(LayoutModel model, String id, double crafts) {
        double required = crafts / model.processes.get(id).performance().craftsPerSecond();
        return model.reactorBonus.containsKey(id)
                ? ReactorGrid.smallestFor(required * (1 + model.reactorBonus.get(id))) : atLeastOne(required);
    }

    private static LayoutNode resized(LayoutNode node, Map<String, Integer> machines, Map<String, Integer> lines) {
        if (machines.containsKey(node.id())) {
            return node.withMachineCount(machines.get(node.id()));
        }
        return lines.containsKey(node.id()) ? node.withLines(lines.get(node.id())) : node;
    }

    static int atLeastOne(double required) {
        return Math.max(1, WholeUnits.toBuild(required));
    }

    private static String conflict(GameDataset dataset, LayoutNode node) {
        return switch (node.type()) {
            case SINK -> dataset.item(node.itemId()).name() + ": tego celu nie da się osiągnąć przy obecnych blokadach i limitach dostaw.";
            case SOURCE -> dataset.item(node.itemId()).name() + ": tej dostawy nie da się w całości zużyć przy pozostałych blokadach.";
            default -> dataset.recipe(node.recipeId()).name()
                    + ": zablokowana wartość nie pasuje do pozostałych blokad, celów i limitów dostaw.";
        };
    }

    private static List<Set<String>> parts(LayoutModel model) {
        Map<String, List<String>> neighbours = new HashMap<>();
        for (Connection connection : model.connections) {
            String source = connection.edge().source();
            String target = connection.edge().target();
            neighbours.computeIfAbsent(source, k -> new ArrayList<>()).add(target);
            neighbours.computeIfAbsent(target, k -> new ArrayList<>()).add(source);
        }
        List<Set<String>> parts = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (String start : model.nodes.keySet()) {
            if (!visited.add(start)) {
                continue;
            }
            Set<String> part = new LinkedHashSet<>();
            Deque<String> open = new ArrayDeque<>(List.of(start));
            while (!open.isEmpty()) {
                String id = open.pop();
                part.add(id);
                neighbours.getOrDefault(id, List.of()).stream().filter(visited::add).forEach(open::push);
            }
            parts.add(part);
        }
        return parts;
    }
}
