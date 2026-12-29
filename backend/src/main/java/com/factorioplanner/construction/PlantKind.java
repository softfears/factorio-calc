package com.factorioplanner.construction;

/** A way of laying out power plants of one source. */
interface PlantKind {

    /** The most that one unit can give, without its own use. */
    double mostWatts();

    /** The smallest unit that gives this much, at most {@link #mostWatts()}, without its own use. It has no poles yet. */
    PlantUnit unit(double watts);

    /** Fewer units would not give steady power. */
    default int leastUnits() {
        return 1;
    }

    /** Whether units one below another are joined by the column of water pipes on their left. */
    default boolean sharesWater() {
        return false;
    }

    default boolean startsAlone() {
        return false;
    }

    /** Distance between the same tiles of neighbouring units; zero to put them as close as they fit. */
    default int pitch() {
        return 0;
    }

    /** Whether units already have their poles. */
    default boolean hasPoles() {
        return false;
    }

    /** Whether only poles with a large area fit, or only those that take one tile. */
    default boolean isField() {
        return false;
    }
}
