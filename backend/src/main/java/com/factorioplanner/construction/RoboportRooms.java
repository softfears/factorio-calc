package com.factorioplanner.construction;

import com.factorioplanner.logistics.Roboport;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * Keeps squares free for roboports before a factory is squeezed, because nothing of their size is left afterwards.
 * Robots carry items over short distances only, so the squares have to be spread over the whole factory.
 */
final class RoboportRooms {

    /** Tiles by which the areas of neighbours overlap, as few of them get the place in the middle of their cell. */
    private static final int OVERLAP = 18;

    private RoboportRooms() {
    }

    /** @return blocks without buildings, one for each cell of a lattice that has room for it */
    static List<Block> find(Roboport roboport, RoutingGrid grid, List<Block> blocks, Tile offset) {
        int size = roboport.size();
        int step = 2 * roboport.logisticDistance() - OVERLAP;
        int columns = Math.ceilDiv(grid.width, step);
        int rows = Math.ceilDiv(grid.height, step);
        List<Area> grounds = blocks.stream().map(b -> b.ground().moved(offset.x(), offset.y())).toList();
        return IntStream.range(0, rows * columns).mapToObj(cell -> {
            Area area = new Area(cell % columns * grid.width / columns, cell / columns * grid.height / rows, grid.width / columns, grid.height / rows);
            return spots(area, size).stream().filter(s -> isFree(s, grid, grounds)).findFirst().orElse(null);
        }).filter(Objects::nonNull).map(s -> Block.empty(size, s.x() - offset.x(), s.y() - offset.y())).toList();
    }

    /** Squares inside the cell, those in its middle first. */
    private static List<Area> spots(Area cell, int size) {
        List<Area> spots = new ArrayList<>();
        // The outermost tiles are for the ends of belts.
        for (int y = Math.max(1, cell.y()); y + size < cell.bottom(); y++) {
            for (int x = Math.max(1, cell.x()); x + size < cell.right(); x++) {
                spots.add(new Area(x, y, size, size));
            }
        }
        double middleX = cell.x() + (cell.width() - size) / 2.0;
        double middleY = cell.y() + (cell.height() - size) / 2.0;
        spots.sort(Comparator.comparingDouble(s -> Math.hypot(s.x() - middleX, s.y() - middleY)));
        return spots;
    }

    private static boolean isFree(Area spot, RoutingGrid grid, List<Area> grounds) {
        for (int y = spot.y(); y < spot.bottom(); y++) {
            for (int x = spot.x(); x < spot.right(); x++) {
                if (grid.owner[grid.tile(x, y)] != RoutingGrid.FREE) {
                    return false;
                }
            }
        }
        return grounds.stream().noneMatch(spot::isWithinOneTileOf);
    }
}
