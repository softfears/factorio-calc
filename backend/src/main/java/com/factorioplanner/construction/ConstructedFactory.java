package com.factorioplanner.construction;

import java.util.List;

/**
 * A factory laid out on the game's grid.
 *
 * @param wires     electric wires between poles, as positions in the list of entities
 * @param ports     belts and pipes that end at the edge, from west to east
 * @param omissions machines of the plan that are not part of it
 * @param warnings  what works differently than planned, for the player
 * @param copies    how many such factories the plan needs
 */
public record ConstructedFactory(List<PlacedEntity> entities, List<Wire> wires, List<Port> ports, List<Omission> omissions,
                                 List<String> warnings, int copies) {

    public record Wire(int from, int to) {
    }

    /**
     * Where the player connects a belt or a pipe.
     *
     * @param isInput   at the northern edge; outputs are at the southern one
     * @param perSecond planned stream
     */
    public record Port(String itemId, boolean isInput, double perSecond, int x, int y) {
    }

    public record Omission(String nodeId, String machineId, String recipeId, int count, Reason reason) {
    }

    /** Why the machines have to be placed by hand. */
    public enum Reason {
        /** Ore, water or soil decides where they stand. */
        NEEDS_PLACE,
        POWER_PLANT,
        /** All products leave the machine mixed on one belt. */
        NEEDS_SORTING,
        ROCKET,
        TOO_MANY_ITEMS
    }
}
