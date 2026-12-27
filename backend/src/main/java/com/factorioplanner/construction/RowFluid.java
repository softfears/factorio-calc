package com.factorioplanner.construction;

import com.factorioplanner.machine.FluidPort;

/**
 * A fluid of a row and the pipe that brings it to every machine.
 *
 * @param port       connection of the machine as it stands
 * @param side       side on which the pipe runs
 * @param exitRow    where the underground pipe from the machine comes up
 * @param trunkRow   where the pipe along the whole row lies
 */
record RowFluid(String fluid, boolean isOutput, FluidPort port, RowSide side, int exitRow, int trunkRow) {

    /** Connections at the short ends need a column of their own beside the machine. */
    boolean isBeside() {
        return port.side() == FluidPort.Side.EAST || port.side() == FluidPort.Side.WEST;
    }

    /** Column of the pipe that leaves the machine, counted from the machine's left edge. */
    int column(int machineWidth) {
        return switch (port.side()) {
            case NORTH, SOUTH -> port.offset();
            case WEST -> -1;
            case EAST -> machineWidth;
        };
    }
}
