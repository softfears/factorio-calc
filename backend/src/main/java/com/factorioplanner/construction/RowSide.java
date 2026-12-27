package com.factorioplanner.construction;

import com.factorioplanner.machine.FluidPort;

/** A long side of a row of machines. */
enum RowSide {
    TOP(Direction.NORTH), BOTTOM(Direction.SOUTH);

    final Direction outwards;

    RowSide(Direction outwards) {
        this.outwards = outwards;
    }

    RowSide other() {
        return this == TOP ? BOTTOM : TOP;
    }

    /** Row of tiles at a distance from machines whose top is at zero; 1 touches them. */
    int row(int distance, int machineHeight) {
        return this == TOP ? -distance : machineHeight - 1 + distance;
    }

    boolean faces(FluidPort.Side side) {
        return side == (this == TOP ? FluidPort.Side.NORTH : FluidPort.Side.SOUTH);
    }

    /**
     * Lane that inserters fill on an output belt leaving to the west: they drop items on its far half, which is the
     * left lane below the machines and the right lane above them.
     */
    int outputLane() {
        return this == TOP ? 1 : 0;
    }
}
