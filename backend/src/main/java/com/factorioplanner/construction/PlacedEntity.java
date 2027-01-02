package com.factorioplanner.construction;

import com.factorioplanner.production.BeaconSelection;
import com.factorioplanner.production.MachineSetup;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A building on the grid.
 *
 * @param width  tiles taken from west to east, after turning
 * @param height tiles taken from north to south, after turning
 */
public record PlacedEntity(String name, int left, int top, int width, int height, Direction direction, Details details) {

    /** What the player would set in the building's window. */
    public sealed interface Details {
    }

    public record Plain() implements Details {
    }

    /** @param choosesItself furnaces take the recipe from what is put into them, so the player cannot set it */
    public record MachineWork(String recipeId, boolean choosesItself, MachineSetup setup, boolean readsContents) implements Details {
        public MachineWork(String recipeId, boolean choosesItself, MachineSetup setup) {
            this(recipeId, choosesItself, setup, false);
        }
    }

    /** The technology is chosen in the game. */
    public record LaboratoryWork(MachineSetup setup) implements Details {
    }

    public record UndergroundEnd(boolean isEntrance) implements Details {
    }

    /** @param qualityId {@code null} for the normal one */
    public record PoleKind(String qualityId) implements Details {
    }

    /**
     * Sides are seen in the direction of movement; {@code null} means both equally.
     *
     * @param input  side from which items are taken first
     * @param output side that gets items first
     */
    public record SplitterPriority(String input, String output, String filter, String quality) implements Details {
        public SplitterPriority(String input, String output, String filter) {
            this(input, output, filter, null);
        }

        public SplitterPriority(String input, String output) {
            this(input, output, null);
        }
    }

    /** Factorio 2.x: report temperature and fuel on an isolated circuit. */
    public record ReactorReading() implements Details {
    }

    /** Request one cell only when the reactor is cold enough and has no fuel. */
    public record ReactorDecider(int temperature) implements Details {
    }

    public record ReactorFuelInserter() implements Details {
    }

    /** Charge sensor and hysteresis-controlled output for the protected nuclear grid. */
    public record StartupAccumulator() implements Details {
    }

    public record StartupPowerLatch() implements Details {
    }

    public record StartupPowerSwitch() implements Details {
    }

    /** Moves an excess isotope only when the entire local catalyst inventory exceeds the seed. */
    public record KovarexSurplus() implements Details {
    }

    /** Feeds the seed bank (ore) or the catalyst chest (rare isotope) only below the reserve. */
    public record KovarexSeedSupply(boolean rare) implements Details {
    }

    /** Top up the local U-238 loop only below one enrichment charge. */
    public record KovarexCommonSupply() implements Details {
    }

    /** Releases fuel cells after the first enrichment charge is ready. */
    public record FuelGate() implements Details {
    }

    /** Retains the start signal while catalysts move between inventories. */
    public record KovarexStartupLatch() implements Details {
    }

    /** The inserter moves only these items. */
    public record InserterFilter(List<String> itemIds) implements Details {
    }

    /** Speeds up the machines around it. */
    public record BeaconWork(BeaconSelection selection) implements Details {
    }

    /**
     * Robots that a roboport asks the rest of its network for. The game has this since 2.0.
     */
    public record RobotRequest(int constructionRobots, int logisticRobots) implements Details {
    }

    /**
     * What robots keep in a chest.
     *
     * @param items how many of each item
     * @param group chests with the same name share the order: changing it in one changes it in all of them; {@code null} for
     *              an order of this chest alone
     */
    public record ChestOrder(Map<String, Integer> items, String group) implements Details {
    }

    /** A chest from which robots take items. @param slots places that may be filled; {@code null} for all */
    public record OfferChest(Integer slots) implements Details {
    }

    /**
     * A chest in which finished products wait for the player.
     *
     * @param count how many of the item fit in it
     * @param slots places that may be filled
     */
    public record StockChest(String itemId, int count, int slots) implements Details {
    }

    /** The inserter works only while the robots' network has fewer of the item. */
    public record StockLimit(String itemId, int count) implements Details {
    }

    /** A sign with an item on it. */
    public record Sign(String itemId, boolean isFluid, String text) implements Details {
    }

    /** A piece of track. Pieces may lie across each other. @param sixteenth direction in sixteenths of a turn, clockwise from north */
    public record Rail(int sixteenth) implements Details {
    }

    /**
     * A station on the right side of the track that its direction follows.
     *
     * @param limit how many trains may come at once; {@code null} when wires tell it, together with the priority
     */
    public record TrainStop(String station, Integer limit) implements Details {
    }

    /** Stands on the track, facing its direction. @param order {@code null} for wagons, which follow their locomotive */
    public record RollingStock(TrainOrder order) implements Details {
    }

    /**
     * What a train does over and over.
     *
     * @param cargo  units of the item with which it leaves the first station
     * @param refuel where it goes when little fuel is left
     * @param fuelId what it burns
     */
    public record TrainOrder(String itemId, boolean isFluid, String load, String unload, int cargo, String refuel, String fuelId) {
    }

    /**
     * A chest at a station.
     *
     * @param slots places that may be filled
     */
    public record CargoChest(int slots) implements Details {
    }

    /**
     * A combinator that counts {@code signal operation constant}.
     *
     * @param signal name of the first operand; an item or a fluid when it is not a virtual signal
     * @param output virtual signal with the result
     */
    public record Arithmetic(String signal, SignalKind kind, String operation, int constant, String output) implements Details {
    }

    public enum SignalKind {
        ITEM, FLUID, VIRTUAL
    }

    static final Details PLAIN = new Plain();
    /** Building for {@link Sign}; the writer leaves it out where the game does not have it. */
    public static final String SIGN = "display-panel";

    static PlacedEntity small(String name, Tile tile, Direction direction, Details details) {
        return new PlacedEntity(name, tile.x(), tile.y(), 1, 1, direction, details);
    }

    public double centreX() {
        return left + width / 2.0;
    }

    public double centreY() {
        return top + height / 2.0;
    }

    /** Seen in a mirror that stands west or east of it, north or south of it, or both. Machines keep their direction. */
    PlacedEntity flipped(boolean isAcross, boolean isDown) {
        Direction turned = direction;
        if (!(details instanceof MachineWork || details instanceof LaboratoryWork || details instanceof BeaconWork)
                && (direction.dx != 0 && isAcross || direction.dy != 0 && isDown)) {
            turned = direction.opposite();
        }
        return new PlacedEntity(name, isAcross ? -left - width : left, isDown ? -top - height : top, width, height, turned, details);
    }

    /** See {@link Direction#LEFT_TURN}. */
    PlacedEntity turned() {
        // The game does not turn these.
        boolean isRigid = details instanceof PoleKind || details instanceof Sign || details instanceof LaboratoryWork || details instanceof BeaconWork
                || details instanceof RobotRequest || details instanceof ChestOrder || details instanceof OfferChest || details instanceof StockChest
                || details instanceof CargoChest || details instanceof Rail;
        Details turned = details instanceof Rail(int sixteenth) ? new Rail((sixteenth + 12) % 16) : details;
        return new PlacedEntity(name, top, -left - width, height, width, isRigid ? direction : direction.turned(Direction.LEFT_TURN), turned);
    }

    /** After half a turn around the corner between the tiles. Unlike in a mirror, everything keeps working. */
    PlacedEntity turnedAround() {
        boolean isRigid = details instanceof PoleKind || details instanceof MachineWork || details instanceof LaboratoryWork || details instanceof BeaconWork
                || details instanceof CargoChest;
        Details turned = details instanceof Rail(int sixteenth) ? new Rail(RailShape.isStraight(name) ? sixteenth : (sixteenth + 8) % 16) : details;
        return new PlacedEntity(name, -left - width, -top - height, width, height, isRigid ? direction : direction.opposite(), turned);
    }

    PlacedEntity moved(int x, int y) {
        return new PlacedEntity(name, left + x, top + y, width, height, direction, details);
    }

    List<Tile> tiles() {
        List<Tile> tiles = new ArrayList<>();
        for (int x = left; x < left + width; x++) {
            for (int y = top; y < top + height; y++) {
                tiles.add(new Tile(x, y));
            }
        }
        return tiles;
    }
}
