package com.factorioplanner.production;

/** Whether the furnaces are built together with the rest of the factory. */
public enum Smelting {
    /** Ore comes in and the furnaces stand at the head of the factory. */
    INCLUDED,
    /** The factory takes ready plates; the furnaces are a part and a blueprint of their own. */
    SEPARATE
}
