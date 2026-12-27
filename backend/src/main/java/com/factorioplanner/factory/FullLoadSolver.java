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
 * Finds the smallest growth of a drawing that lets every machine work without a break. Nothing gets smaller here:
 * machines at least reach what the placed ones can do, and those with a lock stay exactly there.
 *
 * <p>Lines are results, not limits. What a lock or a limited delivery makes impossible is reported as missing.
 */
final class FullLoadSolver {

    /** Growing any element several times over is still better than leaving a machine without an ingredient. */
    private static final double MISSING = 1e4;
    private static final double GROWTH = 1;
    private static final double MOVEMENT = 1e-7;

    /** An ingredient or a target that cannot be supplied in full. */
    record Need(String nodeId, String itemId) {
    }

    /**
     * @param crafts  crafts per second by machine node
     * @param flows   units per second by connection
     * @param missing missing share by need
     */
    record FullLoad(Map<String, Double> crafts, Map<String, Double> flows, Map<Need, Double> missing) {
    }

    private final LayoutModel model;
    private final LinearProgram program = new LinearProgram();
    private final Map<String, Integer> growth = new LinkedHashMap<>();
    private final Map<String, Integer> flows = new LinkedHashMap<>();
    private final Map<Need, Integer> missing = new LinkedHashMap<>();

    FullLoadSolver(LayoutModel model) {
        this.model = model;
    }

    FullLoad solve() {
        model.connections.forEach(c -> flows.put(c.edge().id(), program.addVariable(MOVEMENT)));
        model.processes.forEach(this::addMachines);
        model.nodes.values().forEach(this::addEndpoint);

        LinearSolution solution = new DualSimplexSolver().solve(program);
        if (!solution.feasible()) {
            throw new IllegalStateException("Missing every ingredient must always be possible");
        }
        double[] values = solution.values();
        Map<String, Double> crafts = new LinkedHashMap<>();
        model.processes.keySet().forEach(id ->
                crafts.put(id, placed(id) + (growth.containsKey(id) ? values[growth.get(id)] : 0)));
        Map<String, Double> flowRates = new LinkedHashMap<>();
        flows.forEach((id, v) -> flowRates.put(id, values[v]));
        Map<Need, Double> missingShares = new LinkedHashMap<>();
        missing.forEach((need, v) -> missingShares.put(need, values[v]));
        return new FullLoad(crafts, flowRates, missingShares);
    }

    /** Processes without a machine have no size of their own and only follow their users. */
    private double placed(String id) {
        double capacity = model.capacity(id);
        return Double.isFinite(capacity) ? capacity : 0;
    }

    private void addMachines(String id, Process process) {
        double placed = placed(id);
        boolean mayGrow = model.nodes.get(id).lock() == null;
        if (mayGrow) {
            double single = process.performance() == null ? 1 : process.performance().craftsPerSecond();
            growth.put(id, program.addVariable(GROWTH / Math.max(placed, single)));
        }
        for (String item : process.items()) {
            double net = process.net(item);
            Map<Integer, Double> row = net > 0 ? outgoing(id, item) : incoming(id, item);
            // An unconnected product or ingredient is a loose end of the drawing, not a limit.
            if (net == 0 || row.isEmpty()) {
                continue;
            }
            if (net > 0) {
                row.replaceAll((k, v) -> -v);
            } else if (placed > 0) {
                allowMissing(row, new Need(id, item), -net * placed);
            }
            if (mayGrow) {
                row.put(growth.get(id), net);
            }
            program.addAtLeast(row, -net * placed);
        }
    }

    private void addEndpoint(LayoutNode node) {
        if (node.type() == NodeType.BUS) {
            Map<Integer, Double> row = incoming(node.id(), node.itemId());
            outgoing(node.id(), node.itemId()).keySet().forEach(v -> row.merge(v, -1.0, Double::sum));
            program.addAtLeast(row, 0);
        } else if (node.type() == NodeType.SOURCE && node.ratePerSecond() != null) {
            Map<Integer, Double> row = outgoing(node.id(), node.itemId());
            row.replaceAll((k, v) -> -v);
            program.addAtLeast(row, -node.ratePerSecond());
        } else if (node.type() == NodeType.SINK && node.ratePerSecond() != null) {
            Map<Integer, Double> row = incoming(node.id(), node.itemId());
            allowMissing(row, new Need(node.id(), node.itemId()), node.ratePerSecond());
            program.addAtLeast(row, node.ratePerSecond());
        }
    }

    private void allowMissing(Map<Integer, Double> row, Need need, double amount) {
        int share = program.addVariable(MISSING);
        missing.put(need, share);
        row.put(share, amount);
    }

    /** Lines that carry the flow of an element or connection which now has the given number of them. */
    static int lines(double flow, int current, double capacity) {
        return capacity >= LogisticsCalculator.UNLIMITED ? current : LayoutBalancer.atLeastOne(flow * current / capacity);
    }

    private Map<Integer, Double> outgoing(String id, String item) {
        return streams(c -> c.edge().source().equals(id) && c.edge().itemId().equals(item));
    }

    private Map<Integer, Double> incoming(String id, String item) {
        return streams(c -> c.edge().target().equals(id) && c.edge().itemId().equals(item));
    }

    private Map<Integer, Double> streams(Predicate<Connection> filter) {
        Map<Integer, Double> row = new HashMap<>();
        model.connections.stream().filter(filter).forEach(c -> row.put(flows.get(c.edge().id()), 1.0));
        return row;
    }
}
