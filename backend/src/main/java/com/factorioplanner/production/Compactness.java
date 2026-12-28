package com.factorioplanner.production;

/** How tightly a factory is packed, around its main bus or without one. */
public enum Compactness {
    /** Every area has its own place at the bus and its own belts on it. A compact factory has room to walk. */
    LOOSE,
    /** Areas that make the same item share belts of the bus. A compact factory is as small as its first good arrangement. */
    NORMAL,
    /** Small areas also stand one behind another. A compact factory is squeezed until no row or column can go. */
    TIGHT,
    /** Many deep arrangements are tried, and the smallest one wins. */
    TIGHTEST
}
