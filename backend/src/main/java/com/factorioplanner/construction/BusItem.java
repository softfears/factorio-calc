package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Everything that the main bus does with one item: its place among the others and what is already built. */
final class BusItem {

    final ItemNet net;
    /** Columns from west to east; a fluid has one. */
    int[] columns;
    /** Areas between which the item is on the bus. */
    int firstModule;
    int lastModule;
    /** Belts that come from outside. */
    int suppliedLanes;
    /** Branches and outputs that are still to be built. */
    int tapsLeft;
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

    double usableBelt() {
        return net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE;
    }
}
