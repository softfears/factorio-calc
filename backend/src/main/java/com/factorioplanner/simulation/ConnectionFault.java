package com.factorioplanner.simulation;

import java.util.List;

/**
 * A place that can never work, however long the factory runs.
 *
 * @param recipeId what the machine makes; {@code null} when it has nothing to do or it is about a belt or a pipe
 * @param machineId {@code null} when it is about a belt or a pipe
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
        BLOCKS_THE_BELT,
        /** Trains find nothing at the stations of an item, or something else. The first item is the right one. */
        WRONG_CARGO,
        /** Pipes spread over more than 320 tiles without a pump, so nothing flows in them since 2.0. */
        PIPE_TOO_LONG
    }

    @Override
    public String toString() {
        String place = (recipeId == null ? machineId : recipeId) + " at " + x + "," + y;
        return switch (kind) {
            case LACKS_INGREDIENTS -> place + " never gets " + items;
            case GETS_NOTHING -> place + " gets nothing";
            case GETS_A_MIXTURE -> place + " gets ingredients of several recipes";
            case PIPE_TOO_LONG -> "pipe too long for " + items + " at " + x + "," + y;
            case WRONG_CARGO -> "trains for " + items + " get the wrong cargo or none at " + x + "," + y;
            case BLOCKS_THE_BELT -> items.getFirst() + " blocks " + items.subList(1, items.size()) + " at " + x + "," + y;
        };
    }
}
