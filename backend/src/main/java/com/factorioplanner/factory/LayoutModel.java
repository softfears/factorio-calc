package com.factorioplanner.factory;

import com.factorioplanner.calculation.Process;
import com.factorioplanner.calculation.ProcessFactory;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.Violation;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.production.MachineSetup;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A drawn layout translated to processes and capacities, with impossible connections set aside. */
final class LayoutModel {

    record Connection(LayoutEdge edge, double capacity) {
    }

    final Map<String, LayoutNode> nodes = new LinkedHashMap<>();
    final Map<String, Process> processes = new LinkedHashMap<>();
    /** Units per second that all belts or pipes of a bus carry together, by node id. */
    final Map<String, Double> busCapacities = new LinkedHashMap<>();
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
                        processes.put(node.id(), node.setup() == null ? factory.create(recipe) : factory.create(recipe, setup));
                    }
                }, () -> errors.add(new Violation(path + ".recipeId", "Nieznana receptura: " + node.recipeId())));
            } else if (dataset.findItem(node.itemId()).isEmpty()) {
                errors.add(new Violation(path + ".itemId", "Nieznany przedmiot: " + node.itemId()));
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
        Item item = dataset.item(itemId);
        if (item.isFluid()) {
            return logistics.pipelineCapacity();
        }
        return logistics.beltCapacity(beltId == null ? logistics.defaultBelt() : dataset.belt(beltId));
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
        return null;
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
