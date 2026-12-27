package com.factorioplanner.machine;

/**
 * Where a pipe connects to a machine that faces north.
 *
 * @param offset tile along that side, counted from 0 from the left or from the top
 */
public record FluidPort(Side side, int offset) {

    /** Sides in clockwise order. */
    public enum Side {
        NORTH, EAST, SOUTH, WEST
    }

    /** The same connection after turning a machine with sides of equal length clockwise. */
    public FluidPort turned(int quarterTurns, int machineSize) {
        FluidPort port = this;
        for (int i = 0; i < Math.floorMod(quarterTurns, 4); i++) {
            boolean reversed = port.side == Side.EAST || port.side == Side.WEST;
            port = new FluidPort(Side.values()[(port.side.ordinal() + 1) % 4], reversed ? machineSize - 1 - port.offset : port.offset);
        }
        return port;
    }
}
