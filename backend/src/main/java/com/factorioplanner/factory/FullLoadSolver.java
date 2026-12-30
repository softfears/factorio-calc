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
 * <p>A machine that the targets need only for a small part of its time does not have to be kept busy. One assembling
 * machine makes nuclear fuel for fifty reactors, and feeding it without a break would take dozens of centrifuges.
 *
 * <p>Enough of everything is not all, because a by-product that nobody takes stops its machine. So the same drawing also
 * has to keep all final products busy while whatever is made gets used, which is what cracking is for.
 *
 * <p>Lines are results, not limits. What a lock or a limited delivery makes impossible is reported as missing.
 */
final class FullLoadSolver {

    /** Growing any element several times over is still better than leaving a machine without an ingredient. */
    private static final double MISSING = 1e4;
    private static final double GROWTH = 1;
    private static final double MOVEMENT = 1e-7;
    /** How many times what the targets need a machine may take. With twice, small factories took up to twice as long to start in the game. */
    private static final double RESERVE = 4;

    /** An ingredient or a target that cannot be supplied in full. */
    record Need(String nodeId, String itemId) {
    }

    /**
     * @param crafts  crafts per second by machine node
     * @param work    crafts per second by machine node for which there have to be ingredients
     * @param flows   units per second by connection
     * @param missing missing share by need
     * @param idle    share of time that makers of final products stand still, although it need not be an ingredient that is missing
     */
    record FullLoad(Map<String, Double> crafts, Map<String, Double> work, Map<String, Double> flows, Map<Need, Double> missing, Map<String, Double> idle) {
    }

    private final LayoutModel model;
    private final Map<String, Double> needed;
    private final LinearProgram program = new LinearProgram();
    private final Map<String, Integer> growth = new LinkedHashMap<>();
    private final Map<String, Integer> flows = new LinkedHashMap<>();
    private final Map<Need, Integer> missing = new LinkedHashMap<>();
    /** What really runs and moves when nothing is left over, and how much of a final product that costs. */
    private final Map<String, Integer> running = new LinkedHashMap<>();
    private final Map<String, Integer> moved = new LinkedHashMap<>();
    private final Map<String, Integer> idle = new LinkedHashMap<>();

    /** Every machine has to work without a break. */
    FullLoadSolver(LayoutModel model) {
        this(model, Map.of());
    }

    /** @param needed crafts per second that the targets need, by machine node; the others have to work without a break */
    FullLoadSolver(LayoutModel model, Map<String, Double> needed) {
        this.model = model;
        this.needed = needed;
    }

    FullLoad solve() {
        model.connections.forEach(c -> flows.put(c.edge().id(), program.addVariable(MOVEMENT)));
        model.processes.forEach(this::addMachines);
        model.nodes.values().forEach(this::addEndpoint);
        model.connections.forEach(c -> moved.put(c.edge().id(), program.addVariable(MOVEMENT)));
        model.processes.forEach(this::addRunning);
        model.nodes.values().forEach(this::addRunningEndpoint);

        LinearSolution solution = new DualSimplexSolver().solve(program);
        if (!solution.feasible()) {
            throw new IllegalStateException("Missing every ingredient must always be possible");
        }
        double[] values = solution.values();
        Map<String, Double> crafts = new LinkedHashMap<>();
        model.processes.keySet().forEach(id ->
                crafts.put(id, placed(id) + (growth.containsKey(id) ? values[growth.get(id)] : 0)));
        Map<String, Double> flowRates = new LinkedHashMap<>();
        flows.forEach((id, v) -> flowRates.put(id, Math.max(values[v], values[moved.get(id)])));
        Map<Need, Double> missingShares = new LinkedHashMap<>();
        missing.forEach((need, v) -> missingShares.put(need, values[v]));
        Map<String, Double> idleShares = new LinkedHashMap<>();
        idle.forEach((id, v) -> idleShares.put(id, values[v]));
        Map<String, Double> work = new LinkedHashMap<>();
        model.processes.keySet().forEach(id -> work.put(id, work(id)));
        return new FullLoad(crafts, work, flowRates, missingShares, idleShares);
    }

    /** What the placed machines do when everybody is busy. */
    private double work(String id) {
        double placed = placed(id);
        return needed.containsKey(id) ? Math.min(placed, RESERVE * needed.get(id)) : placed;
    }

    /** Processes without a machine have no size of their own and only follow their users. */
    private double placed(String id) {
        double capacity = model.capacity(id);
        return Double.isFinite(capacity) ? capacity : 0;
    }

    private void addMachines(String id, Process process) {
        double placed = placed(id);
        double work = work(id);
        boolean mayGrow = model.nodes.get(id).lock() == null;
        int more = -1;
        if (mayGrow) {
            double single = process.performance() == null ? 1 : process.performance().craftsPerSecond();
            growth.put(id, program.addVariable(GROWTH / Math.max(placed, single)));
            more = growth.get(id);
            if (work < placed) {
                // The time that is left has to be used up before another machine is added.
                more = program.addVariable(MOVEMENT);
                program.addAtLeast(Map.of(growth.get(id), 1.0, more, -1.0), work - placed);
            }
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
            } else if (work > 0) {
                allowMissing(row, new Need(id, item), -net * work);
            }
            if (mayGrow) {
                row.put(more, net);
            }
            program.addAtLeast(row, -net * work);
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

    /** Whatever a machine makes has to leave it, and it takes no more than it uses. */
    private void addRunning(String id, Process process) {
        int crafts = program.addVariable(MOVEMENT);
        running.put(id, crafts);
        double placed = placed(id);
        if (Double.isFinite(model.capacity(id))) {
            Map<Integer, Double> limit = new HashMap<>(Map.of(crafts, -1.0));
            // More of a final product to use up what is left over would leave more over elsewhere, without end.
            if (growth.containsKey(id) && !isFinal(id)) {
                limit.put(growth.get(id), 1.0);
            }
            program.addAtLeast(limit, -placed);
        }
        double work = work(id);
        if (work > 0 && isFinal(id)) {
            int share = program.addVariable(MISSING);
            idle.put(id, share);
            program.addAtLeast(Map.of(crafts, 1.0, share, work), work);
        }
        for (String item : process.items()) {
            double net = process.net(item);
            Map<Integer, Double> row = moved(net > 0 ? outgoing(id, item) : incoming(id, item));
            if (net != 0 && !row.isEmpty()) {
                row.put(crafts, -Math.abs(net));
                addEquality(row);
            }
        }
    }

    /** Whether all its products leave the drawing. */
    private boolean isFinal(String id) {
        return model.nodes.get(id).type() == NodeType.MACHINES && model.connections.stream().filter(c -> c.edge().source().equals(id))
                .allMatch(c -> model.nodes.get(c.edge().target()).type() == NodeType.SINK);
    }

    /** That targets are reached is already sure: their makers are either final or grown for them. */
    private void addRunningEndpoint(LayoutNode node) {
        if (node.type() == NodeType.BUS) {
            Map<Integer, Double> row = moved(incoming(node.id(), node.itemId()));
            moved(outgoing(node.id(), node.itemId())).keySet().forEach(v -> row.put(v, -1.0));
            addEquality(row);
        } else if (node.type() == NodeType.SOURCE && node.ratePerSecond() != null) {
            Map<Integer, Double> row = moved(outgoing(node.id(), node.itemId()));
            row.replaceAll((k, v) -> -v);
            program.addAtLeast(row, -node.ratePerSecond());
        } else if (node.type() == NodeType.SINK && node.ratePerSecond() != null
                && model.connections.stream().anyMatch(c -> c.edge().target().equals(node.id()) && !isFinal(c.edge().source()))) {
            // It does not take what is left over from an item that others use as well.
            Map<Integer, Double> row = moved(incoming(node.id(), node.itemId()));
            row.replaceAll((k, v) -> -v);
            program.addAtLeast(row, -node.ratePerSecond());
        }
    }

    private Map<Integer, Double> moved(Map<Integer, Double> row) {
        Map<Integer, Double> same = new HashMap<>();
        moved.forEach((id, v) -> {
            if (row.containsKey(flows.get(id))) {
                same.put(v, 1.0);
            }
        });
        return same;
    }

    private void addEquality(Map<Integer, Double> row) {
        program.addAtLeast(row, 0);
        Map<Integer, Double> negated = new HashMap<>();
        row.forEach((k, v) -> negated.put(k, -v));
        program.addAtLeast(negated, 0);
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
