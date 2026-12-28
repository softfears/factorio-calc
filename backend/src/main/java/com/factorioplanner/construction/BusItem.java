package com.factorioplanner.construction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    int uses;
    /** Machines often fill one side of a belt only. What others need is spread over both, so that the bus carries all it can. */
    boolean isEvenedOut;

    /** Belts in use, from west to east. Branches leave the one that is nearest to their area. */
    final List<BusLane> lanes = new ArrayList<>();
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
    /** The belt for this pack and another one, or {@code null} when the item has belts of its own. */
    PackColumn packs;
    /** Which lane of that belt the pack takes. */
    boolean isWestLane;

    /** One belt that collects packs from several areas and takes them to the laboratories. */
    static final class PackColumn {
        final PackLine line;
        /** Its place on the bus; it stands alone, because packs turn beside it to enter from the west. */
        final BusItem place;
        final Set<String> present = new LinkedHashSet<>();
        /** {@code null} until the first pack arrives. */
        BusLane lane;

        PackColumn(PackLine line, ItemNet net) {
            this.line = line;
            this.place = new BusItem(net);
            place.columns = new int[1];
            place.packs = this;
            place.firstModule = Integer.MAX_VALUE;
            place.lastModule = Integer.MAX_VALUE;
        }
    }

    BusItem(ItemNet net) {
        this.net = net;
    }

    boolean isFluid() {
        return net.belt == null;
    }

    double usableBelt() {
        return net.belt.itemsPerSecond() * TrackPlanner.USABLE_SHARE;
    }
}
