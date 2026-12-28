package com.factorioplanner.production;

/** How tightly a factory is packed around its main bus. */
public enum Compactness {
    /** Every area has its own place at the bus and its own belts on it, with free rows between them. */
    LOOSE,
    /** Areas that make the same item share belts of the bus. */
    NORMAL,
    /** Small areas also stand one behind another, and rows with nothing but straight belts are taken out. */
    TIGHT,
    /** Free columns are taken out too, and of many arrangements the smallest one wins. */
    TIGHTEST
}
