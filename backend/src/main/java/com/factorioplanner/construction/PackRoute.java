package com.factorioplanner.construction;

import com.factorioplanner.production.LaboratoryPlace;
import com.factorioplanner.production.LaboratoryPlace.Side;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * The way of the common pack belts from below the factory to the laboratories, which may stand anywhere around it.
 *
 * <p>The belts run side by side and never change their order: the first one is always on the left, seen in the direction of
 * movement. They pass the factory below and on its eastern side; the western side stays free for everything else that
 * enters or leaves there. For laboratories to the west the caller mirrors the factory.
 *
 * @param field      where the laboratories stand
 * @param isAcross   whether the belts enter them from the east instead of the west
 * @param isDown     whether the belts enter them at the bottom instead of the top
 * @param isReversed whether the last belt is the outermost one in the field instead of the first
 * @param paths      corners of every belt, up to the tile before the field
 */
record PackRoute(Area field, boolean isAcross, boolean isDown, boolean isReversed, List<List<Tile>> paths) {

    /** Free tiles between the field and anything else, for poles and for the player to walk. */
    private static final int CLEARANCE = 3;
    /** Farther away nobody would build them, and the way there would not fit in the blueprint. */
    private static final int FARTHEST = 200;

    /** The side of the factory that is nearest to the wanted place. */
    static Side side(LaboratoryPlace place, Area factory, int width, int height) {
        if (!place.hasOwnPlace()) {
            return place.side();
        }
        int left = place.x() + width;
        int right = factory.width() - place.x();
        int top = place.y() + height;
        int bottom = factory.height() - place.y();
        // How far it would have to move to leave the factory on that side; nothing when it is already there.
        int least = Math.max(0, Math.min(Math.min(left, right), Math.min(top, bottom)));
        return left <= least ? Side.LEFT : right <= least ? Side.RIGHT : bottom <= least ? Side.BOTTOM : Side.TOP;
    }

    /**
     * @param side    where the laboratories stand, never {@link Side#LEFT}
     * @param wanted  place chosen by the player, or an area anywhere with the right size
     * @param isMoved whether the player has chosen it
     * @param factory everything that is already built
     * @param starts  first free tile of every belt, from east to west
     * @param row     first row that is free below the factory
     */
    static PackRoute find(Side side, Area wanted, boolean isMoved, Area factory, List<Tile> starts, int row) {
        Area near = new Area(factory.x() - FARTHEST - wanted.width(), factory.y() - FARTHEST - wanted.height(),
                factory.width() + 2 * FARTHEST + wanted.width(), row - factory.y() + 2 * FARTHEST + wanted.height());
        Area kept = wanted.at(Math.clamp(wanted.x(), near.x(), near.right()), Math.clamp(wanted.y(), near.y(), near.bottom()));
        return switch (side) {
            case RIGHT -> besideFactory(kept, isMoved, factory, starts, row);
            case TOP -> aboveFactory(kept, isMoved, factory, starts, row);
            default -> belowFactory(kept, isMoved, starts, row);
        };
    }

    private static PackRoute besideFactory(Area wanted, boolean isMoved, Area factory, List<Tile> starts, int row) {
        int count = starts.size();
        int nearest = factory.right() + 1 + count + CLEARANCE;
        // Without a wish the lowest belt runs straight into the field.
        Area field = isMoved ? wanted.at(Math.max(wanted.x(), nearest), wanted.y()) : wanted.at(nearest, row + count - wanted.height());
        IntUnaryOperator below = i -> row + i;
        boolean isDown = Math.abs(field.bottom() - 1 - below.applyAsInt(count - 1)) < Math.abs(field.y() - row);
        IntUnaryOperator entry = i -> isDown ? field.bottom() - 1 - LaboratoryField.HEADER * (count - 1 - i) : field.y() + LaboratoryField.HEADER * i;
        List<List<Tile>> paths = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            boolean isNorthward = entry.applyAsInt(i) < below.applyAsInt(i);
            int column = factory.right() + 1 + (isNorthward ? i : count - 1 - i);
            paths.add(List.of(starts.get(i), new Tile(starts.get(i).x(), below.applyAsInt(i)), new Tile(column, below.applyAsInt(i)),
                    new Tile(column, entry.applyAsInt(i)), new Tile(field.x() - 1, entry.applyAsInt(i))));
        }
        return new PackRoute(field, false, isDown, isDown, paths);
    }

    private static PackRoute aboveFactory(Area wanted, boolean isMoved, Area factory, List<Tile> starts, int row) {
        int lowest = factory.y() - CLEARANCE - wanted.height();
        Area field = isMoved ? wanted.at(wanted.x(), Math.min(wanted.y(), lowest)) : wanted.at(factory.right() - wanted.width(), lowest);
        int east = Math.max(factory.right() + 1, field.right() + CLEARANCE);
        List<List<Tile>> paths = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++) {
            int entry = field.bottom() - 1 - LaboratoryField.HEADER * i;
            paths.add(List.of(starts.get(i), new Tile(starts.get(i).x(), row + i), new Tile(east + i, row + i),
                    new Tile(east + i, entry), new Tile(field.right(), entry)));
        }
        return new PackRoute(field, true, true, false, paths);
    }

    private static PackRoute belowFactory(Area wanted, boolean isMoved, List<Tile> starts, int row) {
        int count = starts.size();
        int eastmost = starts.getFirst().x();
        int westmost = starts.getLast().x();
        if (!isMoved) {
            return fromWest(wanted.at(eastmost + CLEARANCE, row + 1), starts);
        }
        Area field = wanted.at(wanted.x(), Math.max(wanted.y(), row + count + CLEARANCE));
        if (field.x() >= eastmost + CLEARANCE) {
            return fromWest(field, starts);
        }
        List<List<Tile>> paths = new ArrayList<>();
        if (field.right() + CLEARANCE <= westmost) {
            for (int i = 0; i < count; i++) {
                int entry = field.y() + LaboratoryField.HEADER * (count - 1 - i);
                paths.add(List.of(starts.get(i), new Tile(starts.get(i).x(), entry), new Tile(field.right(), entry)));
            }
            return new PackRoute(field, true, false, true, paths);
        }
        // It stands right under the belts, so they go around its corner.
        int west = Math.min(field.x() - CLEARANCE, westmost - 1);
        for (int i = 0; i < count; i++) {
            int turn = row + count - 1 - i;
            int entry = field.y() + LaboratoryField.HEADER * i;
            paths.add(List.of(starts.get(i), new Tile(starts.get(i).x(), turn), new Tile(west - i, turn), new Tile(west - i, entry),
                    new Tile(field.x() - 1, entry)));
        }
        return new PackRoute(field, false, false, false, paths);
    }

    private static PackRoute fromWest(Area field, List<Tile> starts) {
        List<List<Tile>> paths = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++) {
            int entry = field.y() + LaboratoryField.HEADER * i;
            paths.add(List.of(starts.get(i), new Tile(starts.get(i).x(), entry), new Tile(field.x() - 1, entry)));
        }
        return new PackRoute(field, false, false, false, paths);
    }
}
