package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Everything connected by one item: elements that make it, elements that use it, and the world outside the blueprint. */
final class ItemNet {

    /** Part of a belt that ore, coal or stone can be expected to fill. */
    static final double ORE_SHARE = 0.5;

    final String item;
    final Set<String> producers = new LinkedHashSet<>();
    final Set<String> consumers = new LinkedHashSet<>();
    /** Fastest belt that the plan uses for the item; {@code null} for fluids. */
    Belt belt;
    /** Units per second to be brought from outside; may be zero although {@link #isSupplied}. */
    double supply;
    /** Units per second planned to leave the blueprint. */
    double delivery;
    boolean isSupplied;
    boolean isDelivered;
    /** Comes from outside straight from drills, or for furnaces only. */
    boolean isOre;
    /** A product of a line of building parts, whose machines work as fast as inserters let them. */
    boolean isNonstop;
    /** Belts of a main bus that have to be left at its end; 0 for as many as the delivery needs. */
    int beltsAtEnd;
    /** The plan draws it as part of a main bus. */
    boolean isOnBus;
    /** How many times more belts than usual it gets, see {@link com.factorioplanner.production.Reinforcement}. */
    double reserve = 1;
    List<Track> tracks = new ArrayList<>();

    /** The net of the plan that this one is a part of, or this one. */
    final ItemNet whole;

    ItemNet(String item) {
        this.item = item;
        this.whole = this;
    }

    private ItemNet(ItemNet other) {
        this.item = other.item;
        this.whole = other.whole;
        this.producers.addAll(other.producers);
        this.consumers.addAll(other.consumers);
        this.belt = other.belt;
        this.supply = other.supply;
        this.delivery = other.delivery;
        this.isSupplied = other.isSupplied;
        this.isDelivered = other.isDelivered;
        this.isOre = other.isOre;
        this.isNonstop = other.isNonstop;
        this.beltsAtEnd = other.beltsAtEnd;
        this.reserve = other.reserve;
    }

    /** The same net in one of several equal parts of the factory. */
    ItemNet part(int parts) {
        ItemNet part = copy();
        part.supply /= parts;
        part.delivery /= parts;
        part.isOnBus = isOnBus;
        return part;
    }

    ItemNet faster(double pace) {
        ItemNet faster = copy();
        faster.supply *= pace;
        faster.delivery *= pace;
        return faster;
    }

    /**
     * Units per second to count on from one belt. Drills along one side of a belt fill only half of it, and the last
     * machines on a longer line would get nothing.
     */
    double beltRate() {
        return belt.itemsPerSecond() * (isOre ? ORE_SHARE : 1) / reserve;
    }

    /** Whether this element makes it for the line's chests. */
    boolean isNonstop(String producer) {
        return isNonstop && producers.contains(producer);
    }

    ItemNet copy() {
        return new ItemNet(this);
    }

    /** A row of machines that puts the item on a belt or takes it from one. */
    record Stop(MachineRow row, boolean isOutput) {

        int entry(String item) {
            return row.entry(item, isOutput);
        }
    }

    /** One belt that runs along the rows from north to south. */
    static final class Track {
        final List<Stop> sources = new ArrayList<>();
        final List<Stop> users = new ArrayList<>();
        final double[] lanes = new double[2];
        /** Comes from the northern edge of the blueprint. */
        boolean isSupplied;
        /** Leaves at the southern edge. */
        boolean isDelivered;
        /** Passes on to the next track what its own users leave. */
        boolean overflows;
        double supply;
        double demand;
    }
}
