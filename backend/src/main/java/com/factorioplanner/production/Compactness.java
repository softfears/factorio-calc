package com.factorioplanner.production;

/** How tightly a factory is packed, around its main bus or without one. */
public enum Compactness {
    /** Every area has its own place at the bus and its own belts on it, with free rows between them. A compact factory has room to walk. */
    LOOSE,
    /** Areas that make the same item share belts of the bus. A compact factory is as small as its first good arrangement. */
    NORMAL,
    /** Small areas also stand one behind another, and free rows are taken out. A compact factory is squeezed until no row or column can go. */
    TIGHT,
    /** Free columns are taken out too, and of many arrangements the smallest one wins. */
    TIGHTEST
}
