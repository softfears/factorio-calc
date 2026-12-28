package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

/**
 * A belt that takes one or two kinds of science packs to the laboratories. Each kind has a lane of its own, because on a
 * common lane a kind that nobody uses would stop the other one.
 *
 * @param west pack on the western lane of the belt, which moves south
 * @param east pack on the eastern lane, or {@code null}
 */
record PackLine(String west, String east, Belt belt) {

    /** Most units of one pack that the belt brings per second. */
    double capacity() {
        return belt.itemsPerSecond() / 2 * TrackPlanner.USABLE_SHARE;
    }

    /** The lanes change places. A single pack has no lane to keep apart from another. */
    PackLine mirrored() {
        return east == null ? this : new PackLine(east, west, belt);
    }

    boolean carries(String item) {
        return item.equals(west) || item.equals(east);
    }
}
