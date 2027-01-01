package com.factorioplanner.production;

/** Whether the furnaces are built together with the rest of the factory, and where they stand. */
public enum Smelting {
    /** Legacy saved plans and internal parts blocks; not offered in regular factory layout selection. */
    INCLUDED,
    /** The factory takes ready plates; the furnaces are a part and a blueprint of their own. */
    SEPARATE,
    /** All furnaces stand together to the left of the finished factory on the map, and their belts lead into it. */
    CENTRE_WEST,
    CENTRE_EAST,
    CENTRE_NORTH,
    CENTRE_SOUTH,
    /**
     * Only in plans saved before the sides counted on the map: west of the factory, seen with its inputs at the top. Beside
     * a main bus that runs to the right, this is below it.
     */
    CENTRE_LEFT,
    /** The same to the east. */
    CENTRE_RIGHT;

    public boolean isCentre() {
        return this != INCLUDED && this != SEPARATE;
    }
}
