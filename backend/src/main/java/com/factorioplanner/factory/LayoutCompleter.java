package com.factorioplanner.factory;

import com.factorioplanner.calculation.CalculationResult;
import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RateUnit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Builds whatever supplies the unconnected ingredients of a drawing, all the way down to raw materials. */
public final class LayoutCompleter {

    /** An ingredient that nothing delivers yet. */
    private record Need(String nodeId, String itemId, double perSecond) {
    }

    private final ProductionCalculator calculator;
    private final LayoutGenerator generator;
    private final LayoutBalancer balancer;

    public LayoutCompleter(ProductionCalculator calculator, LayoutGenerator generator, LayoutBalancer balancer) {
        this.calculator = calculator;
        this.generator = generator;
        this.balancer = balancer;
    }

    /**
     * @param chosen elements to supply; empty means all
     * @param reuse  takes items from elements that already make them and enlarges those elements
     */
    public LayoutChange complete(
            GameDataset dataset, ProductionPlan plan, FactoryLayout layout, Set<String> chosen, boolean reuse) {
        new PlanValidator(dataset).validate(plan);
        Set<String> parts = layout.partsLine();
        LayoutChange first = complete(dataset, plan, layout, chosen, reuse, parts, false);
        if (parts.isEmpty()) {
            return first;
        }
        LayoutChange second = complete(dataset, plan, first.layout(), chosen, reuse, parts, true);
        return new LayoutChange(second.layout(), Stream.concat(first.addedNodeIds().stream(), second.addedNodeIds().stream()).toList(),
                Stream.concat(first.conflicts().stream(), second.conflicts().stream()).distinct().toList());
    }

    /**
     * Building parts have furnaces of their own, so neither they nor the factory may take anything from the other.
     *
     * @param parts   elements of the blocks of building parts
     * @param isParts whether to supply these blocks or everything else
     */
    private LayoutChange complete(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, Set<String> chosen, boolean reuse, Set<String> parts,
                                  boolean isParts) {
        LayoutModel model = new LayoutModel(dataset, plan, layout);
        List<Need> needs = model.nodes.keySet().stream().filter(id -> (chosen.isEmpty() || chosen.contains(id)) && parts.contains(id) == isParts)
                .flatMap(id -> needs(model, id).stream()).toList();
        if (needs.isEmpty()) {
            return new LayoutChange(layout, List.of(), List.of());
        }
        Map<String, String> providers = reuse ? providers(model, needs, parts, isParts) : Map.of();
        ProductionPlan missing = planFor(plan, needs, providers.keySet());
        CalculationResult result = calculator.calculate(dataset, missing);
        FactoryLayout chain = generator.generate(dataset, missing, result);

        Joint joint = new Joint(layout, needs, providers);
        List<LayoutNode> added = chain.nodes().stream().filter(joint::isNew).map(n -> n.withId(joint.idOf(n.id()))).toList();
        List<LayoutEdge> edges = new ArrayList<>(layout.edges());
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        chain.edges().forEach(e -> edges.addAll(joint.edges(e, dataset, logistics)));
        List<LayoutNode> nodes = new ArrayList<>(layout.nodes());
        nodes.addAll(added);
        FactoryLayout completed = new FactoryLayout(nodes, edges, layout.groups());

        List<String> addedIds = added.stream().map(LayoutNode::id).toList();
        if (!joint.usesExisting) {
            return new LayoutChange(completed, addedIds, List.of());
        }
        LayoutChange balanced = balancer.balance(dataset, plan, completed);
        return new LayoutChange(balanced.layout(), addedIds, balanced.conflicts());
    }

    private static List<Need> needs(LayoutModel model, String id) {
        LayoutNode node = model.nodes.get(id);
        List<Need> needs = new ArrayList<>();
        switch (node.type()) {
            case MACHINES -> {
                Process process = model.processes.get(id);
                double crafts = model.intendedCrafts(id);
                if (Double.isFinite(crafts)) {
                    process.items().stream().filter(i -> process.net(i) < 0 && !model.hasIncoming(id, i))
                            .forEach(i -> needs.add(new Need(id, i, -process.net(i) * crafts)));
                }
            }
            case SINK -> {
                if (node.ratePerSecond() != null && !model.hasIncoming(id, node.itemId())) {
                    needs.add(new Need(id, node.itemId(), node.ratePerSecond()));
                }
            }
            case BUS -> {
                if (!model.hasIncoming(id, node.itemId())) {
                    needs.add(new Need(id, node.itemId(), takenFrom(model, id)));
                }
            }
            case SOURCE -> {
            }
        }
        return needs.stream().filter(n -> n.perSecond() > 0).toList();
    }

    /** What the users of a bus lane would take from it. */
    private static double takenFrom(LayoutModel model, String busId) {
        return model.connections.stream().map(LayoutModel.Connection::edge).filter(e -> e.source().equals(busId)).mapToDouble(e -> {
            LayoutNode user = model.nodes.get(e.target());
            if (user.type() == NodeType.MACHINES) {
                double crafts = model.intendedCrafts(user.id());
                return Double.isFinite(crafts) ? -model.processes.get(user.id()).net(e.itemId()) * crafts : 0;
            }
            return user.ratePerSecond() == null ? 0 : user.ratePerSecond();
        }).sum();
    }

    /** One element per item: a bus lane first, then machines, then a delivery. Never one that depends on the needs. */
    private static Map<String, String> providers(LayoutModel model, List<Need> needs, Set<String> parts, boolean isParts) {
        Set<String> dependent = new HashSet<>();
        Deque<String> open = new ArrayDeque<>(needs.stream().map(Need::nodeId).toList());
        while (!open.isEmpty()) {
            String id = open.pop();
            if (dependent.add(id)) {
                model.connections.stream().filter(c -> c.edge().source().equals(id)).forEach(c -> open.push(c.edge().target()));
            }
        }
        Map<String, String> providers = new LinkedHashMap<>();
        for (NodeType type : List.of(NodeType.BUS, NodeType.MACHINES, NodeType.SOURCE)) {
            for (LayoutNode node : model.nodes.values()) {
                if (node.type() == type && parts.contains(node.id()) == isParts && !dependent.contains(node.id())) {
                    Set<String> items = type == NodeType.MACHINES ? model.processes.get(node.id()).items() : Set.of(node.itemId());
                    items.stream().filter(i -> model.offers(node.id(), i)).forEach(i -> providers.putIfAbsent(i, node.id()));
                }
            }
        }
        return providers;
    }

    private static ProductionPlan planFor(ProductionPlan plan, List<Need> needs, Set<String> provided) {
        Map<String, Double> amounts = new LinkedHashMap<>();
        needs.forEach(n -> amounts.merge(n.itemId(), n.perSecond(), Double::sum));
        List<ProductionTarget> targets = amounts.entrySet().stream()
                .map(e -> new ProductionTarget(e.getKey(), e.getValue(), RateUnit.PER_SECOND)).toList();
        Set<String> imported = new HashSet<>(plan.importedItems());
        imported.addAll(provided);
        return plan.forGoals(targets, imported);
    }

    /** Replaces the targets of a generated chain with the elements in need, and its deliveries with existing producers. */
    private static final class Joint {
        private final List<Need> needs;
        private final Map<String, String> providers;
        private final String prefix;
        private boolean usesExisting;

        Joint(FactoryLayout layout, List<Need> needs, Map<String, String> providers) {
            this.needs = needs;
            this.providers = providers;
            int number = 1;
            while (startsWith(layout, "chain-" + number + "/")) {
                number++;
            }
            this.prefix = "chain-" + number + "/";
        }

        private static boolean startsWith(FactoryLayout layout, String prefix) {
            return layout.nodes().stream().anyMatch(n -> n.id().startsWith(prefix));
        }

        boolean isNew(LayoutNode node) {
            boolean target = node.type() == NodeType.SINK && node.ratePerSecond() != null;
            return !target && !(node.type() == NodeType.SOURCE && providers.containsKey(node.itemId()));
        }

        String idOf(String chainId) {
            return prefix + chainId;
        }

        List<LayoutEdge> edges(LayoutEdge edge, GameDataset dataset, LogisticsCalculator logistics) {
            String item = edge.itemId();
            String source = idOf(edge.source());
            if (edge.source().equals("source/" + item) && providers.containsKey(item)) {
                source = providers.get(item);
                usesExisting = true;
            }
            if (!edge.target().equals("target/" + item)) {
                return List.of(connection(source, idOf(edge.target()), edge, edge.lines()));
            }
            String from = source;
            return needs.stream().filter(n -> n.itemId().equals(item)).map(n -> connection(from, n.nodeId(), edge,
                    Math.max(1, logistics.transport(dataset.item(item), n.perSecond()).built()))).toList();
        }

        private static LayoutEdge connection(String source, String target, LayoutEdge edge, int lines) {
            return new LayoutEdge(source + ">" + target + ">" + edge.itemId(), source, target, edge.itemId(), edge.beltId(), lines);
        }
    }
}
