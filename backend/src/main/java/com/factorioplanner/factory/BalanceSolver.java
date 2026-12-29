package com.factorioplanner.factory;

import com.factorioplanner.calculation.DualSimplexSolver;
import com.factorioplanner.calculation.LinearProgram;
import com.factorioplanner.calculation.LinearSolution;
import com.factorioplanner.calculation.Process;
import com.factorioplanner.factory.LayoutModel.Connection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds how fast every element of one connected part of a drawing has to work.
 *
 * <p>Fixed values are locks and targets. Final products without either are goals too, but they give way: they keep
 * their size unless a fixed value forces a change, and then all of them change by the same factor. Everything between
 * raw materials and final products follows from the recipes. Machine numbers and belts are results here, not limits.
 *
 * <p>Solved in three steps: first how closely the fixed values can be met, then the products and what is left over, and
 * then the shortest way there. The last step must not touch the ones before. In one sum, a large factory would save
 * more on the way by making nothing than its products are worth.
 */
final class BalanceSolver {

    private enum Step { FIXED_VALUES, PRODUCTS, WAY }

    /** Costs of the second step. Making less only to leave nothing over is never worth it, making more is. */
    private static final double UNEVENLY_LESS = 1e4;
    private static final double LESS = 100;
    private static final double SURPLUS = 1;
    private static final double UNEVEN = 1e-2;
    private static final double RESIZED = 1e-4;

    /** Costs of the third step. */
    private static final double LOAD = 1;
    private static final double MOVEMENT = 1e-3;

    private static final double TOLERANCE = 1e-7;

    /**
     * @param crafts  crafts per second by machine node
     * @param flows   units per second by connection
     * @param through units per second by bus
     * @param missed  missing or excess share of a fixed value by node
     */
    record Balance(Map<String, Double> crafts, Map<String, Double> flows, Map<String, Double> through,
                   Map<String, Double> missed) {
    }

    private final LayoutModel model;
    private final Set<String> part;
    private final List<Connection> connections;

    BalanceSolver(LayoutModel model, Set<String> part) {
        this.model = model;
        this.part = part;
        this.connections = model.connections.stream().filter(c -> part.contains(c.edge().source())).toList();
    }

    List<Connection> connections() {
        return connections;
    }

    /** Whether anything says how large this part should be. */
    boolean hasAnchor() {
        return part.stream().anyMatch(id -> isFixed(id) || isFinal(id));
    }

    Balance solve() {
        double unavoidable = new Attempt(Step.FIXED_VALUES, 0, 0).solve().missed().values().stream().mapToDouble(Double::doubleValue).sum();
        Attempt products = new Attempt(Step.PRODUCTS, unavoidable, 0);
        products.solve();
        return new Attempt(Step.WAY, unavoidable, products.productCost).solve();
    }

    private boolean isFixed(String id) {
        LayoutNode node = model.nodes.get(id);
        return switch (node.type()) {
            case MACHINES -> node.lock() != null && hasFiniteSize(id);
            case SOURCE -> node.lock() != null && node.ratePerSecond() != null;
            case SINK -> node.ratePerSecond() != null;
            case BUS -> false;
        };
    }

    private boolean hasFiniteSize(String id) {
        double crafts = model.intendedCrafts(id);
        return crafts > 0 && Double.isFinite(crafts);
    }

    /** Machines whose products go nowhere or only to outlets that take whatever comes. */
    private boolean isFinal(String id) {
        return model.nodes.get(id).type() == NodeType.MACHINES && hasFiniteSize(id)
                && connections.stream().filter(c -> c.edge().source().equals(id)).allMatch(c -> {
            LayoutNode target = model.nodes.get(c.edge().target());
            return target.type() == NodeType.SINK && target.ratePerSecond() == null;
        });
    }

    private final class Attempt {
        private final LinearProgram program = new LinearProgram();
        private final Map<String, Integer> crafts = new LinkedHashMap<>();
        private final Map<String, Integer> flows = new LinkedHashMap<>();
        /** Two variables per fixed value: too little and too much. */
        private final Map<String, List<Integer>> misses = new LinkedHashMap<>();
        private final Map<Integer, Double> productCosts = new HashMap<>();
        private final Step step;
        private double productCost;

        Attempt(Step step, double allowedMisses, double allowedProductCost) {
            this.step = step;
            part.stream().filter(model.processes::containsKey).forEach(id -> crafts.put(id, program.addVariable(wayCost(MOVEMENT))));
            connections.forEach(c -> flows.put(c.edge().id(), program.addVariable(wayCost(MOVEMENT))));
            crafts.keySet().forEach(this::addMachines);
            part.stream().map(model.nodes::get).forEach(this::addEndpoint);
            crafts.keySet().stream().filter(BalanceSolver.this::isFixed)
                    .forEach(id -> addFixed(id, new HashMap<>(Map.of(crafts.get(id), 1.0)), model.intendedCrafts(id), true));
            if (step == Step.FIXED_VALUES) {
                return;
            }
            keepFinalProducts();
            Map<Integer, Double> all = new HashMap<>();
            misses.values().forEach(variables -> variables.forEach(v -> all.put(v, -1.0)));
            if (!all.isEmpty()) {
                program.addAtLeast(all, -allowedMisses - TOLERANCE);
            }
            if (step == Step.WAY) {
                shareLoad();
                if (!productCosts.isEmpty()) {
                    // In shares of the smallest cost, so that the tolerance is far below it.
                    Map<Integer, Double> costs = new HashMap<>();
                    productCosts.forEach((v, c) -> costs.put(v, -c / RESIZED));
                    program.addAtLeast(costs, -allowedProductCost / RESIZED * (1 + TOLERANCE) - TOLERANCE);
                }
            }
        }

        private double wayCost(double cost) {
            return step == Step.WAY ? cost : 0;
        }

        private int productVariable(double cost) {
            int variable = program.addVariable(step == Step.PRODUCTS ? cost : 0);
            productCosts.put(variable, cost);
            return variable;
        }

        private void addMachines(String id) {
            Process process = model.processes.get(id);
            int variable = crafts.get(id);
            for (String item : process.items()) {
                double net = process.net(item);
                Map<Integer, Double> row = net > 0 ? outgoing(id, item) : incoming(id, item);
                // An unconnected product or ingredient is a loose end of the drawing, not a limit.
                if (net == 0 || row.isEmpty()) {
                    continue;
                }
                row.put(variable, -Math.abs(net));
                if (net > 0) {
                    double usual = hasFiniteSize(id) ? net * model.intendedCrafts(id) : net;
                    row.put(productVariable(SURPLUS / usual), 1.0);
                }
                addEquality(row, 0);
            }
        }

        private void addEndpoint(LayoutNode node) {
            if (node.type() == NodeType.BUS) {
                Map<Integer, Double> balance = outgoing(node.id(), node.itemId());
                Map<Integer, Double> entering = incoming(node.id(), node.itemId());
                if (!balance.isEmpty() && !entering.isEmpty()) {
                    entering.keySet().forEach(v -> balance.put(v, -1.0));
                    addEquality(balance, 0);
                }
            } else if (node.type() == NodeType.SINK && node.ratePerSecond() != null) {
                addFixed(node.id(), incoming(node.id(), node.itemId()), node.ratePerSecond(), false);
            } else if (node.type() == NodeType.SOURCE && node.ratePerSecond() != null) {
                Map<Integer, Double> delivered = outgoing(node.id(), node.itemId());
                if (node.lock() != null) {
                    addFixed(node.id(), delivered, node.ratePerSecond(), false);
                } else if (!delivered.isEmpty()) {
                    delivered.replaceAll((k, v) -> -v);
                    program.addAtLeast(delivered, -node.ratePerSecond());
                }
            }
        }

        private void addFixed(String id, Map<Integer, Double> amount, double value, boolean mayExceed) {
            amount.replaceAll((k, v) -> v / value);
            List<Integer> variables = new ArrayList<>(List.of(program.addVariable(step == Step.FIXED_VALUES ? 1 : 0)));
            amount.put(variables.getFirst(), 1.0);
            if (mayExceed) {
                variables.add(program.addVariable(step == Step.FIXED_VALUES ? 1 : 0));
                amount.put(variables.getLast(), -1.0);
            }
            misses.put(id, variables);
            addEquality(amount, 1);
        }

        /** Final products that nobody fixed keep their size, or at least the proportions between them. */
        private void keepFinalProducts() {
            List<String> loose = crafts.keySet().stream().filter(id -> isFinal(id) && !isFixed(id)).toList();
            if (loose.isEmpty()) {
                return;
            }
            int factor = program.addVariable(0);
            addSoftEquality(new HashMap<>(Map.of(factor, 1.0)), 1, LESS, RESIZED);
            loose.forEach(id -> addSoftEquality(
                    new HashMap<>(Map.of(crafts.get(id), 1 / model.intendedCrafts(id), factor, -1.0)), 0, UNEVENLY_LESS, UNEVEN));
        }

        /** Several groups that make the same item work equally hard instead of one doing everything. */
        private void shareLoad() {
            Map<String, List<String>> producers = new LinkedHashMap<>();
            for (String id : crafts.keySet()) {
                if (!isFixed(id) && !isFinal(id) && hasFiniteSize(id)) {
                    connections.stream().filter(c -> c.edge().source().equals(id)).map(c -> c.edge().itemId()).distinct()
                            .forEach(item -> producers.computeIfAbsent(item, k -> new ArrayList<>()).add(id));
                }
            }
            producers.values().stream().filter(ids -> ids.size() > 1).forEach(ids -> {
                int highest = program.addVariable(LOAD);
                ids.forEach(id -> program.addAtLeast(
                        Map.of(highest, 1.0, crafts.get(id), -1 / model.intendedCrafts(id)), 0));
            });
        }

        private void addSoftEquality(Map<Integer, Double> row, double value, double lessCost, double moreCost) {
            row.put(productVariable(lessCost), 1.0);
            row.put(productVariable(moreCost), -1.0);
            addEquality(row, value);
        }

        private void addEquality(Map<Integer, Double> row, double value) {
            program.addAtLeast(row, value);
            Map<Integer, Double> negated = new HashMap<>();
            row.forEach((k, v) -> negated.put(k, -v));
            program.addAtLeast(negated, -value);
        }

        private Map<Integer, Double> outgoing(String id, String item) {
            Map<Integer, Double> row = new HashMap<>();
            connections.stream().filter(c -> c.edge().source().equals(id) && c.edge().itemId().equals(item))
                    .forEach(c -> row.put(flows.get(c.edge().id()), 1.0));
            return row;
        }

        private Map<Integer, Double> incoming(String id, String item) {
            Map<Integer, Double> row = new HashMap<>();
            connections.stream().filter(c -> c.edge().target().equals(id) && c.edge().itemId().equals(item))
                    .forEach(c -> row.put(flows.get(c.edge().id()), 1.0));
            return row;
        }

        Balance solve() {
            LinearSolution solution = new DualSimplexSolver().solve(program);
            if (!solution.feasible()) {
                throw new IllegalStateException("Missing every fixed value must always be a valid balance");
            }
            double[] values = solution.values();
            productCost = productCosts.entrySet().stream().mapToDouble(e -> e.getValue() * values[e.getKey()]).sum();
            Map<String, Double> craftRates = new LinkedHashMap<>();
            crafts.forEach((id, v) -> craftRates.put(id, values[v]));
            Map<String, Double> flowRates = new LinkedHashMap<>();
            flows.forEach((id, v) -> flowRates.put(id, values[v]));
            Map<String, Double> through = new HashMap<>();
            part.stream().filter(model.busCapacities::containsKey).forEach(id -> through.put(id, Math.max(
                    total(flowRates, c -> c.edge().source().equals(id)), total(flowRates, c -> c.edge().target().equals(id)))));
            Map<String, Double> missed = new LinkedHashMap<>();
            misses.forEach((id, variables) -> missed.put(id, variables.stream().mapToDouble(v -> values[v]).sum()));
            return new Balance(craftRates, flowRates, through, missed);
        }

        private double total(Map<String, Double> flowRates, java.util.function.Predicate<Connection> filter) {
            return connections.stream().filter(filter).mapToDouble(c -> flowRates.get(c.edge().id())).sum();
        }
    }
}
