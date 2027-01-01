package com.factorioplanner.construction;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * A factory laid out on the game's grid.
 *
 * @param wires     electric wires between poles, as positions in the list of entities
 * @param ports     belts and pipes that end at the edge, from west to east
 * @param omissions machines of the plan that are not part of it
 * @param warnings  what works differently than planned, for the player
 * @param copies    how many such factories the plan needs
 * @param block     where the laboratories stand; {@code null} without them
 * @param defence   what protects it; {@code null} when nothing does
 * @param robots    the network of robots; {@code null} without it
 * @param signalWires red wires between chests, combinators and stations
 */
public record ConstructedFactory(List<PlacedEntity> entities, List<Wire> wires, List<Port> ports, List<Omission> omissions,
                                 List<String> warnings, int copies, LaboratoryBlock block, BuiltDefence defence, RobotService robots,
                                 List<SignalWire> signalWires) {

    public static final String CONSTRUCTION_ROBOT = "construction-robot";
    public static final String LOGISTIC_ROBOT = "logistic-robot";

    ConstructedFactory with(List<PlacedEntity> newEntities) {
        return new ConstructedFactory(newEntities, wires, ports, omissions, warnings, copies, block, defence, robots, signalWires);
    }

    /** The same factory running from left to right instead of from top to bottom. */
    ConstructedFactory turned() {
        return new ConstructedFactory(entities.stream().map(PlacedEntity::turned).toList(), wires,
                ports.stream().map(Port::turned).sorted(Comparator.comparing(Port::isInput).reversed().thenComparingInt(Port::x).thenComparingInt(Port::y)).toList(),
                omissions, warnings, copies, block == null ? null : block.turned(), defence == null ? null : defence.turned(),
                robots == null ? null : robots.turned(), signalWires);
    }

    /** Between two buildings by their position in the list. The outputs of combinators have connections of their own. */
    public record SignalWire(int from, boolean isFromOutput, int to, boolean isToOutput) {
    }

    public record Wire(int from, int to, int fromConnector, int toConnector) {
        public Wire(int from, int to) {
            this(from, to, 5, 5);
        }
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

        /** Where the player continues it. Three tiles wide, so that belts beside it also have room. */
        Stream<Tile> wayOut(int length) {
            return IntStream.rangeClosed(0, length).boxed().flatMap(i -> IntStream.rangeClosed(-1, 1).mapToObj(side -> beside(i, side)));
        }

        /** @param margin free tiles that the way of the belt needs around the area */
        boolean isBlockedBy(Area area, int margin) {
            boolean isInColumn = x >= area.x() - margin && x < area.right() + margin;
            boolean isInRow = y >= area.y() - margin && y < area.bottom() + margin;
            return switch (edge) {
                case NORTH -> isInColumn && area.y() < y;
                case SOUTH -> isInColumn && area.bottom() > y;
                case WEST -> isInRow && area.x() < x;
                case EAST -> isInRow && area.right() > x;
            };
        }

        Tile ahead(int steps) {
            return beside(steps, 0);
        }

        /** @param steps outwards from the end */
        Tile beside(int steps, int side) {
            Direction direction = Direction.values()[edge.ordinal()];
            return new Tile(x + direction.dx * steps + direction.dy * side, y + direction.dy * steps + direction.dx * side);
        }

        Port mirrored() {
            Edge opposite = switch (edge) {
                case WEST -> Edge.EAST;
                case EAST -> Edge.WEST;
                default -> edge;
            };
            return new Port(itemId, isInput, perSecond, -1 - x, y, opposite);
        }

        Port turned() {
            return new Port(itemId, isInput, perSecond, y, -1 - x, Edge.values()[Direction.values()[edge.ordinal()].turned(Direction.LEFT_TURN).ordinal()]);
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

        LaboratoryBlock turned() {
            return new LaboratoryBlock(laboratories.turned(), factory.turned());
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
     * @param supplies           what the network gets from the factory; {@code null} when nothing does
     */
    public record RobotService(List<Area> roboports, List<Area> store, int constructionRobots, int logisticRobots, List<SparePart> spareParts,
                               double constructionShare, double logisticShare, RobotSupplies supplies) {

        public RobotService moved(int byX, int byY) {
            return with(a -> a.moved(byX, byY));
        }

        RobotService turned() {
            return with(Area::turned);
        }

        private RobotService with(UnaryOperator<Area> change) {
            return new RobotService(roboports.stream().map(change).toList(), store.stream().map(change).toList(), constructionRobots, logisticRobots,
                    spareParts, constructionShare, logisticShare, supplies == null ? null : supplies.with(change));
        }
    }

    /**
     * @param offers   items that chests beside the machines and belts keep ready for the robots
     * @param made     spare parts of which the network keeps this many in stock without the player
     * @param workshop where they are made; {@code null} when the factory lacks everything for it
     */
    public record RobotSupplies(List<String> offers, List<SparePart> made, Area workshop) {

        private RobotSupplies with(UnaryOperator<Area> change) {
            return new RobotSupplies(offers, made, workshop == null ? null : change.apply(workshop));
        }
    }

    /** @param qualityId {@code null} for the normal one */
    public record SparePart(String itemId, String qualityId, int count) {
    }

    /**
     * @param factory   what the defence surrounds
     * @param items     how many of every building it takes
     * @param idleWatts electric power while there are no enemies
     */
    public record BuiltDefence(Area factory, Map<String, Integer> items, List<AmmoSupply> ammo, double idleWatts) {

        BuiltDefence turned() {
            return new BuiltDefence(factory.turned(), items, ammo, idleWatts);
        }

        public BuiltDefence moved(int byX, int byY) {
            return new BuiltDefence(factory.moved(byX, byY), items, ammo, idleWatts);
        }
    }

    /**
     * Where the player puts the ammunition.
     *
     * @param itemId the simplest one that fits
     * @param chests how many chests take it
     * @param onBelt how much of it lies on the belt before every turret gets some; zero when each turret has its own chest
     * @param order  how much robots keep in every chest; zero when the player fills them
     */
    public record AmmoSupply(String itemId, int chests, int onBelt, int order) {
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
