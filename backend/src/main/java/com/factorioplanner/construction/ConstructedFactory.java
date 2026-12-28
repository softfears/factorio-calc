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
 * @param block     where the laboratories stand; {@code null} without them
 * @param robots    the network of robots; {@code null} without it
 */
public record ConstructedFactory(List<PlacedEntity> entities, List<Wire> wires, List<Port> ports, List<Omission> omissions,
                                 List<String> warnings, int copies, LaboratoryBlock block, RobotService robots) {

    public static final String CONSTRUCTION_ROBOT = "construction-robot";
    public static final String LOGISTIC_ROBOT = "logistic-robot";

    public record Wire(int from, int to) {
    }

    /**
     * Where the player connects a belt or a pipe.
     *
     * @param perSecond planned stream
     */
    public record Port(String itemId, boolean isInput, double perSecond, int x, int y, Edge edge) {

        /** Inputs are at the northern edge and outputs at the southern one, unless laboratories are in the way. */
        Port(String itemId, boolean isInput, double perSecond, int x, int y) {
            this(itemId, isInput, perSecond, x, y, isInput ? Edge.NORTH : Edge.SOUTH);
        }

        Port mirrored() {
            Edge opposite = switch (edge) {
                case WEST -> Edge.EAST;
                case EAST -> Edge.WEST;
                default -> edge;
            };
            return new Port(itemId, isInput, perSecond, -1 - x, y, opposite);
        }

        public Port moved(int byX, int byY) {
            return new Port(itemId, isInput, perSecond, x + byX, y + byY, edge);
        }
    }

    public enum Edge {
        NORTH, EAST, SOUTH, WEST
    }

    /** The laboratories with their inserters and belts, which move as one, and the factory that they stand beside. */
    public record LaboratoryBlock(Area laboratories, Area factory) {

        LaboratoryBlock mirrored() {
            return new LaboratoryBlock(laboratories.mirrored(), factory.mirrored());
        }

        public LaboratoryBlock moved(int byX, int byY) {
            return new LaboratoryBlock(laboratories.moved(byX, byY), factory.moved(byX, byY));
        }
    }

    /**
     * Robots that repair and rebuild the factory.
     *
     * @param roboports          tiles that they take
     * @param store              chests for spare parts, as tiles
     * @param constructionRobots robots to put into the roboports, from where they spread by themselves
     * @param spareParts         what the store needs to replace destroyed buildings
     * @param constructionShare  part of the factory's area in which robots repair and build
     * @param logisticShare      part of the area in which they carry items
     */
    public record RobotService(List<Area> roboports, List<Area> store, int constructionRobots, int logisticRobots, List<SparePart> spareParts,
                               double constructionShare, double logisticShare) {

        public RobotService moved(int byX, int byY) {
            return new RobotService(roboports.stream().map(a -> a.moved(byX, byY)).toList(), store.stream().map(a -> a.moved(byX, byY)).toList(),
                    constructionRobots, logisticRobots, spareParts, constructionShare, logisticShare);
        }
    }

    /** @param qualityId {@code null} for the normal one */
    public record SparePart(String itemId, String qualityId, int count) {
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
