package com.factorioplanner.construction;

import java.util.List;

/**
 * One long edge of the main bus with the areas along it. Positions count from the bus outwards: the nearest belt has
 * a negative one, areas begin at 1.
 *
 * @param isEast whether the areas stand east of the bus
 * @param axis   sum of a position and its column on the western edge, where they run against each other
 */
record BusEdge(boolean isEast, int axis) {

    int column(int position) {
        return isEast ? position : axis - position;
    }

    /** Position of the end of the building that is nearer to the bus. */
    int position(PlacedEntity entity) {
        return isEast ? entity.left() : axis - (entity.left() + entity.width() - 1);
    }

    /** Step from one column to the next one outwards. */
    int step() {
        return isEast ? 1 : -1;
    }

    Direction outwards() {
        return isEast ? Direction.EAST : Direction.WEST;
    }

    Direction inwards() {
        return outwards().opposite();
    }

    /** The output of a splitter on a belt of the bus that is nearer to the areas. */
    String outerOutput() {
        return isEast ? "left" : "right";
    }

    /** The output of a splitter on a belt of the bus that is farther from the areas. */
    String innerOutput() {
        return isEast ? "right" : "left";
    }

    /** From the farthest to the nearest. */
    <T> List<T> outwards(List<T> fromWestToEast) {
        return isEast ? fromWestToEast : fromWestToEast.reversed();
    }
}
