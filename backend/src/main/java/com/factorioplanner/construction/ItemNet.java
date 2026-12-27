package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Everything connected by one item: elements that make it, elements that use it, and the world outside the blueprint. */
final class ItemNet {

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
    /** The plan draws it as part of a main bus. */
    boolean isOnBus;
    List<Track> tracks = new ArrayList<>();

    ItemNet(String item) {
        this.item = item;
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
