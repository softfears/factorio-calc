package com.factorioplanner.production;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Where the laboratories of an exported factory stand: on one side of it, or where the user has moved them. The belts with
 * packs follow them.
 *
 * @param side ignored when both coordinates are given; {@code null} means below the factory
 * @param x    tiles from the western edge of the factory to the laboratories, negative to the west of it
 * @param y    tiles from the northern edge of the factory to the laboratories, negative to the north of it
 */
public record LaboratoryPlace(Side side, @Min(-LARGEST) @Max(LARGEST) Integer x, @Min(-LARGEST) @Max(LARGEST) Integer y) {

    /** Beyond any factory that fits in a blueprint. */
    private static final int LARGEST = 100_000;

    public static final LaboratoryPlace DEFAULT = new LaboratoryPlace(Side.BOTTOM, null, null);

    public enum Side {
        LEFT, RIGHT, TOP, BOTTOM
    }

    public LaboratoryPlace {
        side = side == null ? Side.BOTTOM : side;
    }

    public boolean hasOwnPlace() {
        return x != null && y != null;
    }
}
