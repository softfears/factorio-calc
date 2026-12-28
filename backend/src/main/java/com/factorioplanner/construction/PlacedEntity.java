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
    public record MachineWork(String recipeId, boolean choosesItself, MachineSetup setup) implements Details {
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
    public record SplitterPriority(String input, String output) implements Details {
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
                || details instanceof RobotRequest || details instanceof ChestOrder || details instanceof OfferChest || details instanceof StockChest;
        return new PlacedEntity(name, top, -left - width, height, width, isRigid ? direction : direction.turned(Direction.LEFT_TURN), details);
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
