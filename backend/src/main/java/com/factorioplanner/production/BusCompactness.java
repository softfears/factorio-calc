package com.factorioplanner.production;

/** How tightly a factory is packed around its main bus. */
public enum BusCompactness {
    /** Every area has its own place at the bus and its own belts on it. */
    LOOSE,
    /** Areas that make the same item share belts of the bus. */
    NORMAL,
    /** Small areas also stand one behind another. */
    TIGHT,
    /** Many deep arrangements are tried, and the smallest one wins. */
    TIGHTEST
}
