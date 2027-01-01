package com.factorioplanner.factory;

import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.MessageNumbers;
import com.factorioplanner.common.Violation;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.ReactorGrid;
import com.factorioplanner.production.MachinePerformance;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.Product;
import com.factorioplanner.recipe.Recipe;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** A drawn layout translated to processes and capacities, with impossible connections set aside. */
final class LayoutModel {

    record Connection(LayoutEdge edge, double capacity) {
    }

    final Map<String, LayoutNode> nodes = new LinkedHashMap<>();
    final Map<String, Process> processes = new LinkedHashMap<>();
    /** Units per second that all belts or pipes of a bus carry together, by node id. */
    final Map<String, Double> busCapacities = new LinkedHashMap<>();
    /** Neighbour bonus of elements that are groups of reactors, by node id. */
    final Map<String, Double> reactorBonus = new LinkedHashMap<>();
    final List<Connection> connections = new ArrayList<>();
    /** Connections that match no production dependency. They carry nothing. */
    final List<Violation> violations = new ArrayList<>();

    LayoutModel(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        loadNodes(dataset, plan, layout);
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        for (LayoutEdge edge : layout.edges()) {
            String problem = problemWith(edge, dataset);
            if (problem != null) {
                violations.add(new Violation(edge.id(), problem));
            } else {
                connections.add(new Connection(edge, edge.lines() * lineCapacity(edge.itemId(), edge.beltId(), dataset, logistics)));
            }
        }
        layout.nodes().stream().filter(n -> n.type() == NodeType.BUS).forEach(n -> busCapacities.put(n.id(),
                (n.lines() == null ? 1 : n.lines()) * lineCapacity(n.itemId(), n.beltId(), dataset, logistics)));
    }

    private void loadNodes(GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        List<Violation> errors = new ArrayList<>();
        ProcessFactory factory = new ProcessFactory(dataset, plan);
        PlanValidator validator = new PlanValidator(dataset);
        Set<String> reactors = dataset.recipes().stream().map(Recipe::neighbourBonusFrom).filter(Objects::nonNull).collect(Collectors.toSet());
        boolean grouped = plan.power() == null || plan.power().groupedReactors();
        for (LayoutNode node : layout.nodes()) {
            String path = "nodes[" + node.id() + "]";
            if (nodes.put(node.id(), node) != null) {
                errors.add(new Violation(path, "Powtórzony identyfikator elementu"));
            } else if (node.type() == NodeType.MACHINES) {
                dataset.findRecipe(node.recipeId()).ifPresentOrElse(recipe -> {
                    MachineSetup setup = node.setup() == null ? MachineSetup.EMPTY : node.setup();
                    int before = errors.size();
                    validator.validateSetup(path + ".setup", recipe, setup, plan, errors);
                    if (errors.size() == before) {
                        processes.put(node.id(), factory.create(recipe, node.setup(), neighbourBonus(node, recipe, dataset, plan, layout)));
                        MachinePerformance performance = processes.get(node.id()).performance();
                        if (grouped && performance != null && reactors.contains(performance.machine().id())) {
                            reactorBonus.put(node.id(), ReactorGrid.bonus(count(node)));
                        }
                    }
                }, () -> errors.add(new Violation(path + ".recipeId", "Nieznana receptura: " + node.recipeId())));
            } else if (dataset.findItem(node.itemId()).isEmpty()) {
                errors.add(new Violation(path + ".itemId", "Nieznany przedmiot: " + node.itemId()));
            }
        }
        Set<String> edgeIds = new HashSet<>();
        for (LayoutEdge edge : layout.edges()) {
            if (!edgeIds.add(edge.id())) {
                errors.add(new Violation("edges[" + edge.id() + "].id", "Powtórzony identyfikator połączenia"));
            }
        }
        layout.edges().stream().filter(e -> e.beltId() != null && dataset.findBelt(e.beltId()).isEmpty())
                .forEach(e -> errors.add(new Violation("edges[" + e.id() + "].beltId", "Nieznany taśmociąg: " + e.beltId())));
        layout.nodes().stream().filter(n -> n.beltId() != null && dataset.findBelt(n.beltId()).isEmpty())
                .forEach(n -> errors.add(new Violation("nodes[" + n.id() + "].beltId", "Nieznany taśmociąg: " + n.beltId())));
        if (!errors.isEmpty()) {
            throw new InvalidRequestException("Układ fabryki zawiera błędy.", errors);
        }
    }

    private static double lineCapacity(String itemId, String beltId, GameDataset dataset, LogisticsCalculator logistics) {
        return logistics.lineCapacity(dataset.item(itemId), beltId == null ? null : dataset.belt(beltId));
    }

    /**
     * Reactors of one element stand together. A generator takes plasma from all reactors in the drawing, so it gets
     * their average bonus.
     */
    private static double neighbourBonus(
            LayoutNode node, Recipe recipe, GameDataset dataset, ProductionPlan plan, FactoryLayout layout) {
        String reactor = recipe.neighbourBonusFrom();
        if (reactor == null || plan.power() != null && !plan.power().groupedReactors()) {
            return 0;
        }
        if (dataset.findMachine(reactor).filter(m -> m.canRun(recipe)).isPresent()) {
            return ReactorGrid.bonus(count(node));
        }
        List<Integer> groups = layout.nodes().stream().filter(n -> dataset.findRecipe(n.recipeId())
                .filter(r -> dataset.machine(reactor).canRun(r)).isPresent()).map(LayoutModel::count).toList();
        int reactors = groups.stream().mapToInt(Integer::intValue).sum();
        return reactors == 0 ? 0 : groups.stream().mapToDouble(n -> n * ReactorGrid.bonus(n)).sum() / reactors;
    }

    private static int count(LayoutNode node) {
        return node.machineCount() == null ? 0 : node.machineCount();
    }

    private String problemWith(LayoutEdge edge, GameDataset dataset) {
        if (!nodes.containsKey(edge.source()) || !nodes.containsKey(edge.target())) {
            return "Połączenie prowadzi do elementu, którego nie ma w układzie.";
        }
        String item = dataset.findItem(edge.itemId()).map(Item::name).orElse(edge.itemId());
        if (!offers(edge.source(), edge.itemId())) {
            return "Element początkowy nie wytwarza: " + item + ".";
        }
        if (!accepts(edge.target(), edge.itemId())) {
            return "Element końcowy nie zużywa: " + item + ".";
        }
        return tooCold(edge);
    }

    /** Steam of a boiler reaches a turbine, but gives only a fraction of its power. */
    private String tooCold(LayoutEdge edge) {
        Process source = processes.get(edge.source());
        Process target = processes.get(edge.target());
        if (source == null || target == null) {
            return null;
        }
        Double needed = target.recipe().ingredients().stream().filter(i -> i.item().equals(edge.itemId()))
                .map(Ingredient::minimumTemperature).filter(Objects::nonNull).findFirst().orElse(null);
        Double given = source.recipe().products().stream().filter(p -> p.item().equals(edge.itemId()))
                .map(Product::temperature).filter(Objects::nonNull).findFirst().orElse(null);
        return needed == null || given == null || given >= needed ? null
                : "Para jest za zimna: ma " + MessageNumbers.decimal(given) + "°C, a potrzeba " + MessageNumbers.decimal(needed) + "°C.";
    }

    boolean offers(String nodeId, String item) {
        LayoutNode node = nodes.get(nodeId);
        return switch (node.type()) {
            case MACHINES -> processes.get(nodeId).net(item) > 0;
            case SOURCE, BUS -> node.itemId().equals(item);
            case SINK -> false;
        };
    }

    private boolean accepts(String nodeId, String item) {
        LayoutNode node = nodes.get(nodeId);
        return switch (node.type()) {
            case MACHINES -> processes.get(nodeId).net(item) < 0;
            case SINK, BUS -> node.itemId().equals(item);
            case SOURCE -> false;
        };
    }

    /** Largest craft rate of the placed machines; unlimited for processes without a machine. */
    double capacity(String nodeId) {
        Process process = processes.get(nodeId);
        if (process.performance() == null) {
            return Double.POSITIVE_INFINITY;
        }
        Integer count = nodes.get(nodeId).machineCount();
        return (count == null ? 0 : count) * process.performance().craftsPerSecond();
    }

    /** Craft rate the machines are meant to reach: the locked stream or all of them working. */
    double intendedCrafts(String nodeId) {
        NodeLock lock = nodes.get(nodeId).lock();
        if (lock != null && lock.keepsStream()) {
            double net = Math.abs(processes.get(nodeId).net(lock.itemId()));
            if (net > 0) {
                return lock.ratePerSecond() / net;
            }
        }
        return capacity(nodeId);
    }

    /** What all placed machines craft and move per second when they work without a break. */
    double movement() {
        return processes.entrySet().stream().filter(e -> Double.isFinite(capacity(e.getKey()))).mapToDouble(e -> capacity(e.getKey())
                * (1 + e.getValue().items().stream().mapToDouble(i -> Math.abs(e.getValue().net(i))).sum())).sum();
    }

    /** Whether nothing takes any product of the machines, so they end the drawing instead of being cut off. */
    boolean isOpenEnd(String nodeId) {
        return connections.stream().noneMatch(c -> c.edge().source().equals(nodeId));
    }

    boolean hasIncoming(String nodeId, String item) {
        return connections.stream().anyMatch(c -> c.edge().target().equals(nodeId) && c.edge().itemId().equals(item));
    }

    boolean hasOutgoing(String nodeId, String item) {
        return connections.stream().anyMatch(c -> c.edge().source().equals(nodeId) && c.edge().itemId().equals(item));
    }
}
