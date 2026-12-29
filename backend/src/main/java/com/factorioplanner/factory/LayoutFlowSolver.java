package com.factorioplanner.factory;

import com.factorioplanner.calculation.DualSimplexSolver;
import com.factorioplanner.calculation.LinearProgram;
import com.factorioplanner.calculation.LinearSolution;
import com.factorioplanner.calculation.Process;
import com.factorioplanner.factory.LayoutModel.Connection;
import com.factorioplanner.logistics.LogisticsCalculator;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Finds the steady state of a drawn factory: the largest common share of all targets that machines, belts and
 * supplies allow, then as much of every single target as possible.
 *
 * <p>Unlike in the planning calculation, products must leave the machine. A by-product without an outlet stops
 * production here exactly as it does in the game. Machines with no outlet at all are the open end of the drawing:
 * their products are taken as collected, and they work with whatever the targets leave them.
 */
final class LayoutFlowSolver {

    private static final double COMMON_SHORTAGE = 1000;
    private static final double SINGLE_SHORTAGE = 10;
    /** Small enough that a target never gives up a visible share for an open end. */
    private static final double OPEN_END_IDLE = 0.01;
    /** Less in a large factory. Otherwise all its ways together would cost more than standing still. */
    private static final double MOVEMENT = 1e-7;
    private static final double ALL_MOVEMENT = 1e-4;

    /**
     * @param crafts crafts per second by node id
     * @param flows  units per second by edge id
     */
    record Flows(Map<String, Double> crafts, Map<String, Double> flows) {
    }

    private final LayoutModel model;
    private final LinearProgram program = new LinearProgram();
    private final Map<String, Integer> craftVariables = new LinkedHashMap<>();
    private final Map<String, Integer> flowVariables = new LinkedHashMap<>();

    LayoutFlowSolver(LayoutModel model) {
        this.model = model;
    }

    Flows solve() {
        double movement = Math.min(MOVEMENT, ALL_MOVEMENT / Math.max(1, model.movement()));
        model.processes.forEach((id, p) -> craftVariables.put(id, program.addVariable(movement)));
        model.connections.forEach(c -> flowVariables.put(c.edge().id(), program.addVariable(movement)));
        model.processes.forEach(this::addMachines);
        model.connections.stream().filter(c -> c.capacity() < LogisticsCalculator.UNLIMITED).forEach(c -> program.addAtLeast(Map.of(flowVariables.get(c.edge().id()), -1.0), -c.capacity()));
        model.busCapacities.forEach(this::addBus);
        int commonShortage = program.addVariable(COMMON_SHORTAGE);
        model.nodes.values().forEach(node -> addEndpoint(node, commonShortage));

        LinearSolution solution = new DualSimplexSolver().solve(program);
        if (!solution.feasible()) {
            throw new IllegalStateException("Standing still must always be a valid state of a factory");
        }
        return new Flows(read(craftVariables, solution), read(flowVariables, solution));
    }

    private void addMachines(String nodeId, Process process) {
        int crafts = craftVariables.get(nodeId);
        double capacity = model.capacity(nodeId);
        if (Double.isFinite(capacity)) {
            program.addAtLeast(Map.of(crafts, -1.0), -capacity);
        }
        boolean isOpenEnd = model.isOpenEnd(nodeId);
        if (isOpenEnd && Double.isFinite(capacity) && capacity > 0) {
            program.addAtLeast(Map.of(crafts, 1 / capacity, program.addVariable(OPEN_END_IDLE), 1.0), 1);
        }
        for (String item : process.items()) {
            double net = process.net(item);
            if (net > 0 && !isOpenEnd) {
                Map<Integer, Double> row = outgoing(nodeId, item);
                row.put(crafts, -net);
                addEquality(row);
            } else if (net < 0) {
                Map<Integer, Double> row = incoming(nodeId, item);
                row.put(crafts, net);
                addEquality(row);
            }
        }
    }

    /** What enters a bus leaves it, and all its users share the same belts. */
    private void addBus(String nodeId, double capacity) {
        String item = model.nodes.get(nodeId).itemId();
        Map<Integer, Double> entering = incoming(nodeId, item);
        Map<Integer, Double> balance = outgoing(nodeId, item);
        entering.keySet().forEach(v -> balance.put(v, -1.0));
        addEquality(balance);
        if (capacity < LogisticsCalculator.UNLIMITED) {
            entering.replaceAll((k, v) -> -v);
            program.addAtLeast(entering, -capacity);
        }
    }

    private void addEquality(Map<Integer, Double> row) {
        program.addAtLeast(row, 0);
        Map<Integer, Double> negated = new HashMap<>();
        row.forEach((k, v) -> negated.put(k, -v));
        program.addAtLeast(negated, 0);
    }

    private void addEndpoint(LayoutNode node, int commonShortage) {
        if (node.ratePerSecond() == null) {
            return;
        }
        if (node.type() == NodeType.SOURCE) {
            Map<Integer, Double> row = outgoing(node.id(), node.itemId());
            row.replaceAll((k, v) -> -v);
            program.addAtLeast(row, -node.ratePerSecond());
        } else if (node.type() == NodeType.SINK) {
            // Shares of the demand instead of units, so that targets of different size are treated alike.
            Map<Integer, Double> shares = incoming(node.id(), node.itemId());
            shares.replaceAll((k, v) -> v / node.ratePerSecond());
            Map<Integer, Double> common = new HashMap<>(shares);
            common.put(commonShortage, 1.0);
            program.addAtLeast(common, 1);
            Map<Integer, Double> single = new HashMap<>(shares);
            single.put(program.addVariable(SINGLE_SHORTAGE), 1.0);
            program.addAtLeast(single, 1);
            Map<Integer, Double> limit = new HashMap<>();
            shares.forEach((k, v) -> limit.put(k, -v));
            program.addAtLeast(limit, -1);
        }
    }

    private Map<Integer, Double> outgoing(String nodeId, String item) {
        return streams(c -> c.edge().source().equals(nodeId) && c.edge().itemId().equals(item));
    }

    private Map<Integer, Double> incoming(String nodeId, String item) {
        return streams(c -> c.edge().target().equals(nodeId) && c.edge().itemId().equals(item));
    }

    private Map<Integer, Double> streams(Predicate<Connection> filter) {
        Map<Integer, Double> row = new HashMap<>();
        model.connections.stream().filter(filter).forEach(c -> row.put(flowVariables.get(c.edge().id()), 1.0));
        return row;
    }

    private static Map<String, Double> read(Map<String, Integer> variables, LinearSolution solution) {
        Map<String, Double> values = new LinkedHashMap<>();
        variables.forEach((id, v) -> values.put(id, solution.values()[v]));
        return values;
    }
}
