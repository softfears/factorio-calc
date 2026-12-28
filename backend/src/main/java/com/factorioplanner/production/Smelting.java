package com.factorioplanner.production;

/** Whether the furnaces are built together with the rest of the factory. */
public enum Smelting {
    /** Ore comes in and the furnaces stand at the head of the factory. */
    INCLUDED,
    /** The factory takes ready plates; the furnaces are a part and a blueprint of their own. */
    SEPARATE,
    /** All furnaces stand together west of the factory, seen with its inputs at the top, and their belts lead into it. */
    CENTRE_LEFT,
    /** The same to the east. */
    CENTRE_RIGHT;

    public boolean isCentre() {
        return this == CENTRE_LEFT || this == CENTRE_RIGHT;
    }
}
