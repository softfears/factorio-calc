package com.factorioplanner.construction;

import com.factorioplanner.construction.BeltLine.Pin;
import com.factorioplanner.construction.Block.Lane;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Divides the stream of an item among belts, so that no lane carries more than it can. */
final class BeltLinePlanner {

    private static final double TOLERANCE = 1e-4;

    private final ItemNet net;
    private final double capacity;
    private final List<BeltLine> lines = new ArrayList<>();

    private BeltLinePlanner(ItemNet net) {
        this.net = net;
        this.capacity = net.beltRate() * TrackPlanner.USABLE_SHARE * (1 + TOLERANCE);
    }

    static List<BeltLine> plan(ItemNet net, List<Block> blocks) {
        BeltLinePlanner planner = new BeltLinePlanner(net);
        pins(net, blocks, true).forEach(planner::assignSource);
        planner.supply();
        planner.assignUsers(new ArrayList<>(pins(net, blocks, false)));
        planner.deliver();
        planner.joinUnused();
        planner.linkOverflow();
        planner.lines.removeIf(l -> l.sources.isEmpty() && l.users.isEmpty() && l.overflow == null && !l.isDelivered);
        return planner.lines;
    }

    /** @return items per second that the users of these belts will miss */
    static double shortage(List<BeltLine> lines) {
        double shortage = 0;
        double carried = 0;
        for (BeltLine line : lines) {
            double available = Math.min(line.net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE, line.supply + carried);
            shortage += Math.max(0, line.demand - available);
            carried = line.overflow == null ? 0 : Math.max(0, available - line.demand);
        }
        return shortage;
    }

    private static List<Pin> pins(ItemNet net, List<Block> blocks, boolean isOutput) {
        return blocks.stream().flatMap(b -> b.lanes.stream())
                .filter(l -> (isOutput ? net.producers : net.consumers).contains(l.task.nodeId()) && l.line.isOutput() == isOutput
                        && l.line.items().contains(net.item))
                .map(l -> new Pin(l, net.item))
                .sorted(Comparator.comparing(Pin::isRecoveredUranium).reversed()
                        .thenComparing(Comparator.comparingDouble(Pin::rate).reversed())).toList();
    }

    private void assignSource(Pin source) {
        Lane lane = source.lane();
        for (BeltLine line : lines) {
            for (boolean isEast : new boolean[]{lane.movesEast(), !lane.movesEast()}) {
                if ((isEast == lane.movesEast() || !lane.flow.isFixed) && hasRoom(line, source, isEast)) {
                    lane.moveEast(isEast);
                    add(line, source);
                    return;
                }
            }
        }
        add(addLine(), source);
    }

    private BeltLine addLine() {
        BeltLine line = new BeltLine(net);
        lines.add(line);
        return line;
    }

    private boolean hasRoom(BeltLine line, Pin source, boolean isEast) {
        double[] rates = rates(source, isEast);
        return hasRoom(line.lanes[0], rates[0]) && hasRoom(line.lanes[1], rates[1]);
    }

    /** A machine that alone makes more than one lane carries fills it, whichever belt it gets. */
    private boolean hasRoom(double present, double added) {
        return added == 0 || present == 0 || present + added <= capacity / 2;
    }

    private static double[] rates(Pin source, boolean isEast) {
        double[] rates = new double[2];
        List<Integer> filled = source.lane().line.lanes();
        filled.forEach(l -> rates[isEast ? l : 1 - l] = source.rate() / filled.size());
        return rates;
    }

    private void add(BeltLine line, Pin source) {
        double[] rates = rates(source, source.lane().movesEast());
        line.lanes[0] += rates[0];
        line.lanes[1] += rates[1];
        line.supply += source.rate();
        line.sources.add(source);
        // Only a line that needs both of its lanes depends on the side from which it is filled.
        if (line.sources.size() > 1 && line.supply > capacity / 2) {
            line.sources.forEach(s -> s.lane().flow.isFixed = true);
        }
    }

    private void supply() {
        double missing = net.supply;
        if (!net.isSupplied || missing < TOLERANCE && !lines.isEmpty()) {
            return;
        }
        if (!lines.isEmpty()) {
            missing -= fill(lines.getLast());
        }
        while (missing > TOLERANCE || lines.isEmpty()) {
            missing -= fill(addLine());
        }
    }

    /** A belt from outside is as full as the player can make it. */
    private double fill(BeltLine line) {
        double room = Math.max(0, capacity - line.supply);
        if (room > TOLERANCE) {
            line.isSupplied = true;
            line.supply += room;
        }
        return room;
    }

    /** Every belt gets the largest users it can satisfy, and the rest of its items moves on to the next one. */
    private void assignUsers(List<Pin> waiting) {
        double tolerance = TOLERANCE * net.belt.itemsPerSecond();
        double carried = 0;
        for (int i = 0; i < lines.size() || !waiting.isEmpty(); i++) {
            if (i == lines.size()) {
                if (net.isSupplied) {
                    fill(addLine());
                } else if (waiting.getLast().rate() > carried + tolerance) {
                    break;
                } else {
                    addLine();
                }
            }
            BeltLine line = lines.get(i);
            // With the spare machines, or the last user would move on to a belt that brings items for it on one lane only.
            double brought = Math.min(capacity, line.supply + spare(line) + carried);
            // Nothing evens out what a belt from outside lacks, and machines take more than planned until all belts are full.
            double available = net.isSupplied ? Math.min(brought, capacity / (1 + RowTask.SPARE)) : brought;
            for (Pin user : List.copyOf(waiting)) {
                if (user.rate() <= available + tolerance) {
                    assign(line, user);
                    waiting.remove(user);
                    available -= user.rate();
                }
            }
            if (line.users.isEmpty() && brought >= capacity * 0.999 && !waiting.isEmpty()) {
                // Too much to share a belt, so this machine gets a whole one.
                assign(line, waiting.removeFirst());
                available = 0;
            }
            carried = Math.max(0, available);
        }
        // Not enough for everyone: the shortage is shared by the users of the last belt, to which the others pass on what they have left.
        waiting.forEach(u -> assign(lines.getLast(), u));
    }

    private static double spare(BeltLine line) {
        return line.sources.stream().mapToDouble(s -> s.rate() * Math.min(RowTask.SPARE, 1 / s.lane().task.utilization() - 1)).sum();
    }

    /** Machines on a belt that nobody takes from work for the users that lack most. A belt of their own would lead out of the factory. */
    private void joinUnused() {
        List<BeltLine> unused = lines.stream().filter(l -> l.users.isEmpty() && !l.isDelivered && !l.sources.isEmpty()).toList();
        if (unused.size() == lines.size()) {
            return;
        }
        lines.removeAll(unused);
        for (BeltLine line : unused) {
            BeltLine other = lines.stream().max(Comparator.comparingDouble(l -> l.demand - l.supply)).orElseThrow();
            line.sources.forEach(s -> add(other, s));
        }
    }

    private static void assign(BeltLine line, Pin user) {
        line.demand += user.rate();
        line.users.add(user);
    }

    private int lastUsed() {
        int last = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).users.isEmpty()) {
                last = i;
            }
        }
        return last;
    }

    /** What leaves the blueprint comes from the last belts, after the machines inside have taken their part. */
    private void deliver() {
        if (net.isDelivered) {
            lines.subList(lastUsed(), lines.size()).forEach(l -> l.isDelivered = true);
        }
    }

    /** Belts whose own items are not enough take what the ones before them leave. */
    private void linkOverflow() {
        double missing = 0;
        for (int i = lines.size() - 1; i > 0; i--) {
            BeltLine line = lines.get(i);
            missing = Math.max(0, line.demand + missing - line.supply);
            if (missing > line.demand * TOLERANCE + TOLERANCE || line.isDelivered && !line.isSupplied) {
                lines.get(i - 1).overflow = line;
            } else {
                missing = 0;
            }
        }
    }
}
