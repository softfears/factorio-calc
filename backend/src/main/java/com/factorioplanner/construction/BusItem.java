package com.factorioplanner.construction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Everything that the main bus does with one item: its place among the others and what is already built. */
final class BusItem {

    /** What gets through where two belts enter a third one from its sides. In the game it was four fifths. */
    static final double JUNCTION_SHARE = 0.75;
    /** What surely fits on one side of a belt. */
    static final double SIDE_SHARE = 0.35;
    /**
     * Part of an item from which on its user can wait. Less than that goes first: science packs are used up in equal numbers, so a
     * cheap one that gets nothing, such as the automation science pack, holds up the laboratories as much as an expensive one.
     */
    static final double SMALL_SHARE = 0.1;

    final ItemNet net;
    /** Columns from west to east; a fluid has one. */
    int[] columns;
    /** Areas between which the item is on the bus. */
    int firstModule;
    int lastModule;
    /** Belts that come from outside. */
    int suppliedLanes;
    /** Sides of the remaining branches, in construction order. */
    final Deque<Boolean> branchSides = new ArrayDeque<>();
    /** Outputs that are still to be built. */
    int joinsLeft;
    /** Items per second for the areas that have no branch yet and for what stands at the end of the bus. */
    double demand;
    /** The same for all areas together. */
    double wholeDemand;
    int uses;
    /** Machines often fill one side of a belt only. What others need is spread over both, so that the bus carries all it can. */
    boolean isEvenedOut;

    /** Belts in use, from west to east. Branches leave the one that is nearest to their area. */
    final List<BusLane> lanes = new ArrayList<>();
    /** A mixer is reusable until a tap, join or gather changes its flow. */
    private List<BusLane> balancedLanes = List.of();

    boolean hasCompleteBalance() {
        int size = lanes.size();
        // Three alternating splitters leave a small residual imbalance. Reuse its
        // six-row mixer only when the planned remaining load has generous headroom.
        boolean enoughHeadroom = size == 3 && demand <= net.beltRate() * size * 0.85;
        return balancedLanes.equals(lanes) && (size == 2 || size == 4 || enoughHeadroom)
                && lanes.getLast().x - lanes.getFirst().x == size - 1;
    }

    void markBalanced() {
        balancedLanes = List.copyOf(lanes);
    }

    void invalidateBalance() {
        balancedLanes = List.of();
    }
    /** Whether what stands at the end of the bus gets a belt that is filled before all others. Its column is the first one. */
    boolean keepsBelt;
    /** That belt, once it is laid. It has no branches. */
    BusLane kept;
    /** First row in which one of the outer belts is as full as it can be. */
    int readyRow;
    /** Which of them it is. */
    boolean isFullInEast = true;
    /** First row below everything that areas have given to the bus so far. */
    int madeRow;
    /** Rows in which a pipe has connections. */
    final TreeSet<Integer> knots = new TreeSet<>();
    /** Which of its own belts, counted from the first one, an output of an area goes to. */
    final Map<BusModule, Map<ConstructedFactory.Port, Integer>> laneOf = new HashMap<>();

    /** Whether it is made of more than plates and runs short sooner than those. */
    boolean isCostly;
    /** Who gets how much of it; {@code null} for a fluid. */
    final BranchShares shares;

    BusItem(ItemNet net) {
        this.net = net;
        this.shares = net.belt == null ? null : new BranchShares(net.belt.itemsPerSecond());
    }

    int tapsLeft() {
        return branchSides.size();
    }

    /** Whether the belts with branches go on to the end of the bus. */
    boolean goesToEnd() {
        return net.isDelivered && !keepsBelt;
    }

    /** First column of the belts with branches. */
    int firstLane() {
        return keepsBelt ? 1 : 0;
    }

    boolean isFluid() {
        return net.belt == null;
    }

    /**
     * Whether an entrance gets two branches. Machines often empty one side of a belt only. A single branch would then
     * take everything from one side of the bus, while the other side stands. Two branches that meet head-on on one belt
     * take from both sides alike and fill both. One that needs more than a junction lets through uses both sides anyway.
     */
    boolean needsTwoBranches(ConstructedFactory.Port port) {
        double belt = net.belt == null ? 0 : net.belt.itemsPerSecond();
        return port.perSecond() > belt * SIDE_SHARE && port.perSecond() <= belt * JUNCTION_SHARE;
    }

    double usableBelt() {
        return net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE;
    }
}
