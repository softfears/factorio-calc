package com.factorioplanner.construction;

import java.util.Arrays;
import java.util.List;

/**
 * Looks for the seam that has the least in its way. It goes around blocks, passes empty tiles and belts that it crosses
 * at a right angle without harm, and breaks as few other belts and pipes as possible; those have to be laid anew.
 */
final class SeamFinder {

    /** What a belt or pipe does on a tile, as far as a seam has to know. */
    enum Use {
        EMPTY, UPRIGHT, LEVEL, OTHER
    }

    private static final double IMPOSSIBLE = 1e9;
    private static final double BREAK = 6;
    private static final double BEND = 0.5;
    private static final double EMPTY = 0.1;

    private final RoutingGrid grid;
    private final Use[] uses;
    /** Number of the block that stands on a tile or needs it free. */
    private final int[] solid;
    private final double[] penalty;

    /** @param penalty extra cost of tiles where earlier seams did not work out */
    SeamFinder(RoutingGrid grid, Use[] uses, List<Block> blocks, Tile offset, double[] penalty) {
        this.grid = grid;
        this.uses = uses;
        this.penalty = penalty;
        this.solid = new int[grid.width * grid.height];
        for (int margin = 1; margin >= 0; margin--) {
            for (int i = 0; i < blocks.size(); i++) {
                Area area = blocks.get(i).ground().moved(offset.x(), offset.y());
                for (int y = area.y(); y < Math.min(grid.height, area.bottom() + margin); y++) {
                    for (int x = area.x(); x < Math.min(grid.width, area.right() + margin); x++) {
                        solid[grid.tile(x, y)] = i + 1;
                    }
                }
            }
        }
    }

    /** @return {@code null} when blocks leave no way through */
    Seam find(boolean isUpright) {
        int length = isUpright ? grid.height : grid.width;
        int depth = isUpright ? grid.width : grid.height;
        double[][] cost = new double[length][depth];
        int[][] from = new int[length][depth];
        for (int across = 0; across < depth; across++) {
            cost[0][across] = price(isUpright, 0, across, depth);
        }
        for (int along = 1; along < length; along++) {
            double[] best = cost[along];
            for (int across = 0; across < depth; across++) {
                best[across] = cost[along - 1][across];
                from[along][across] = across;
            }
            bend(isUpright, along, 1, cost[along - 1], best, from[along]);
            bend(isUpright, along, -1, cost[along - 1], best, from[along]);
            for (int across = 0; across < depth; across++) {
                best[across] = Math.min(IMPOSSIBLE, best[across] + price(isUpright, along, across, depth));
            }
        }
        int last = 0;
        for (int across = 1; across < depth; across++) {
            if (cost[length - 1][across] < cost[length - 1][last]) {
                last = across;
            }
        }
        double total = cost[length - 1][last];
        if (total >= IMPOSSIBLE) {
            return null;
        }
        int[] tiles = new int[length];
        for (int along = length - 1; along >= 0; along--) {
            tiles[along] = last;
            last = from[along][last];
        }
        return new Seam(isUpright, tiles, total);
    }

    /** Lets seams move on sideways between two columns. What joins these columns there is torn apart. */
    private void bend(boolean isUpright, int along, int step, double[] before, double[] best, int[] from) {
        double carried = IMPOSSIBLE;
        int origin = 0;
        for (int across = step > 0 ? 1 : before.length - 2; across >= 0 && across < before.length; across += step) {
            carried += tie(isUpright, along, across - step);
            if (before[across - step] + BEND < carried) {
                carried = before[across - step] + BEND;
                origin = across - step;
            }
            if (carried < best[across]) {
                best[across] = carried;
                from[across] = origin;
            }
        }
    }

    private int tile(boolean isUpright, int along, int across) {
        return isUpright ? grid.tile(across, along) : grid.tile(along, across);
    }

    private double price(boolean isUpright, int along, int across, int depth) {
        int tile = tile(isUpright, along, across);
        // The outermost tiles stay, because belts begin and end there.
        if (across == 0 || across == depth - 1 || solid[tile] != 0) {
            return IMPOSSIBLE;
        }
        Direction direction = isUpright ? Direction.SOUTH : Direction.EAST;
        boolean isBroken = uses[tile] == Use.OTHER || uses[tile] == (isUpright ? Use.UPRIGHT : Use.LEVEL)
                || grid.ownerBelow(false, direction, tile) != RoutingGrid.FREE || grid.ownerBelow(true, direction, tile) != RoutingGrid.FREE;
        return penalty[tile] + (isBroken ? BREAK : uses[tile] == Use.EMPTY ? EMPTY : 0);
    }

    private double tie(boolean isUpright, int along, int across) {
        int first = tile(isUpright, along - 1, across);
        int second = tile(isUpright, along, across);
        if (solid[first] != 0 && solid[first] == solid[second]) {
            return IMPOSSIBLE;
        }
        Direction direction = isUpright ? Direction.SOUTH : Direction.EAST;
        return isSame(grid.owner[first], grid.owner[second]) || isSame(grid.ownerBelow(false, direction, first), grid.ownerBelow(false, direction, second))
                || isSame(grid.ownerBelow(true, direction, first), grid.ownerBelow(true, direction, second)) ? BREAK : 0;
    }

    private static boolean isSame(int first, int second) {
        return first > 0 && first == second;
    }
}
