package com.factorioplanner.world;

import com.factorioplanner.world.WorldCensus.Place;
import com.factorioplanner.world.WorldCensus.Terrain;

import java.util.List;

/** Looks for room for a new factory beside the present one. */
final class BuildingSite {

    /** Room around the new factory for belts that lead to it, in tiles. */
    private static final int MARGIN = 10;
    private static final String FREE = ".u";
    /** Land that nobody has seen counts as this many tiles farther away. */
    private static final double UNEXPLORED = 150;

    /**
     * @param x          left edge of the factory
     * @param isFree     whether nothing stands in the way: no water, cliffs, ore, enemies or other buildings
     * @param isExplored whether the player has seen all of the land
     */
    record Site(int x, int y, boolean isFree, boolean isExplored) {
    }

    private final Terrain terrain;
    private final int columns;
    private final int rows;
    /** Sums over all squares above and to the left. */
    private final int[][] closed;
    private final int[][] unseen;

    BuildingSite(Terrain terrain) {
        this.terrain = terrain;
        this.rows = terrain.rows().size();
        this.columns = rows == 0 ? 0 : terrain.rows().getFirst().length();
        this.closed = new int[rows + 1][columns + 1];
        this.unseen = new int[rows + 1][columns + 1];
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                char letter = terrain.rows().get(row).charAt(column);
                closed[row + 1][column + 1] = (FREE.indexOf(letter) < 0 ? 1 : 0) + closed[row][column + 1] + closed[row + 1][column] - closed[row][column];
                unseen[row + 1][column + 1] = (letter == 'u' ? 1 : 0) + unseen[row][column + 1] + unseen[row + 1][column] - unseen[row][column];
            }
        }
    }

    private static int within(int[][] sums, int column, int row, int width, int height) {
        return sums[row + height][column + width] - sums[row][column + width] - sums[row + height][column] + sums[row][column];
    }

    /**
     * The nearest free rectangle.
     *
     * @param near where it should stand if there is room
     * @return {@code null} when there is none
     */
    Site nearest(int width, int height, Place near) {
        int wide = squares(width + 2 * MARGIN);
        int high = squares(height + 2 * MARGIN);
        Site best = null;
        double least = Double.MAX_VALUE;
        for (int row = 0; row + high <= rows; row++) {
            for (int column = 0; column + wide <= columns; column++) {
                if (within(closed, column, row, wide, high) > 0) {
                    continue;
                }
                int left = terrain.x() + column * terrain.cell() + MARGIN;
                int top = terrain.y() + row * terrain.cell() + MARGIN;
                boolean isExplored = within(unseen, column, row, wide, high) == 0;
                double edge = Math.hypot(gap(near.x(), left, width), gap(near.y(), top, height));
                double middle = Math.hypot(left + width / 2.0 - near.x(), top + height / 2.0 - near.y());
                double distance = edge + 0.1 * middle + (isExplored ? 0 : UNEXPLORED);
                if (distance < least) {
                    least = distance;
                    best = new Site(left, top, true, isExplored);
                }
            }
        }
        return best;
    }

    /** What the land is like at a place chosen by the player. */
    Site at(int width, int height, int x, int y) {
        int column = Math.floorDiv(x - terrain.x(), terrain.cell());
        int row = Math.floorDiv(y - terrain.y(), terrain.cell());
        int wide = Math.floorDiv(x + width - 1 - terrain.x(), terrain.cell()) - column + 1;
        int high = Math.floorDiv(y + height - 1 - terrain.y(), terrain.cell()) - row + 1;
        if (column < 0 || row < 0 || column + wide > columns || row + high > rows) {
            return new Site(x, y, false, false);
        }
        return new Site(x, y, within(closed, column, row, wide, high) == 0, within(unseen, column, row, wide, high) == 0);
    }

    private int squares(int tiles) {
        return Math.ceilDiv(tiles, terrain.cell());
    }

    private static double gap(double point, int from, int length) {
        return Math.max(0, Math.max(from - point, point - from - length));
    }

    /** New factories should be close to the laboratories, or to the machines if there are none; drills stand far away. */
    static Place centre(WorldCensus census, int surface) {
        List<WorldCensus.SeenMachine> machines = census.machines().stream().filter(m -> m.surface() == surface && !m.type().equals("mining-drill")).toList();
        List<WorldCensus.SeenMachine> laboratories = machines.stream().filter(m -> m.type().equals("lab")).toList();
        List<WorldCensus.SeenMachine> chosen = laboratories.isEmpty() ? machines : laboratories;
        // The middle one is not pulled away by a single machine at the other end of the world.
        return new Place(chosen.stream().mapToDouble(WorldCensus.SeenMachine::centreX).sorted().skip(chosen.size() / 2).findFirst().orElse(0),
                chosen.stream().mapToDouble(WorldCensus.SeenMachine::centreY).sorted().skip(chosen.size() / 2).findFirst().orElse(0));
    }
}
