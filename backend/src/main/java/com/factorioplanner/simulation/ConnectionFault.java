package com.factorioplanner.simulation;

import java.util.List;

/**
 * A place that can never work, however long the factory runs.
 *
 * @param recipeId what the machine makes; {@code null} when it has nothing to do or it is about a belt
 * @param machineId {@code null} when it is about a belt
 * @param items    what never arrives, or for a belt first the item that blocks and then those that wait behind it
 * @param x        tile in the coordinates of the blueprint
 */
public record ConnectionFault(Kind kind, String recipeId, String machineId, List<String> items, int x, int y) {

    public enum Kind {
        /** Some ingredients do not reach the machine. */
        LACKS_INGREDIENTS,
        /** Nothing reaches a machine that takes what it gets, such as a furnace. */
        GETS_NOTHING,
        /** Such a machine gets ingredients of several recipes. */
        GETS_A_MIXTURE,
        /** An item on a shared belt that nothing further on takes. */
        BLOCKS_THE_BELT
    }

    @Override
    public String toString() {
        String place = (recipeId == null ? machineId : recipeId) + " at " + x + "," + y;
        return switch (kind) {
            case LACKS_INGREDIENTS -> place + " never gets " + items;
            case GETS_NOTHING -> place + " gets nothing";
            case GETS_A_MIXTURE -> place + " gets ingredients of several recipes";
            case BLOCKS_THE_BELT -> items.getFirst() + " blocks " + items.subList(1, items.size()) + " at " + x + "," + y;
        };
    }
}
