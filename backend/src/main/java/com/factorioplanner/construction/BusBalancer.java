package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** Places splitters and underground belts that distribute one item across the main bus. */
final class BusBalancer {

    /** Leaves less than a fiftieth of the difference between three belts. */
    private static final int ROWS_FOR_THREE = 6;
    /** Already placed crossings occupy finite spans. Beyond this limit, reject the impossible routing attempt. */
    private static final int MAX_SEARCH_ROWS = 10_000;

    private final BuildingSite site;
    private final BusRows rows;

    BusBalancer(BuildingSite site, BusRows rows) {
        this.site = site;
        this.rows = rows;
    }

    /**
     * Mixes the belts of an item, so that each of them brings and carries the same share. Without it the belt nearest to
     * the areas would run all the time while the farthest one stands. Groups are mixed one by one and then through their
     * nearest belts, which leaves a small difference between groups.
     */
    int balance(Belt belt, List<BusLane> lanes, int firstRow) {
        List<List<BusLane>> groups = new ArrayList<>();
        for (BusLane lane : lanes) {
            if (groups.isEmpty() || groups.getLast().getLast().x + 1 != lane.x) {
                groups.add(new ArrayList<>());
            }
            groups.getLast().add(lane);
        }
        int row = balanceGroups(belt, groups, firstRow);
        if (groups.size() > 1) {
            int below = row;
            for (int i = 0; i + 1 < groups.size(); i++) {
                below = exchange(belt, groups.get(i).getLast(), groups.get(i + 1).getFirst(), below);
            }
            row = balanceGroups(belt, groups, below);
        }
        return row;
    }

    private int balanceGroups(Belt belt, List<List<BusLane>> groups, int firstRow) {
        return groups.stream().filter(g -> g.size() > 1).mapToInt(g -> balanceGroup(belt, g, firstRow)).max().orElse(firstRow);
    }

    /** Mixes the belts on both sides of the free columns between two groups. @return first row below */
    private int exchange(Belt belt, BusLane west, BusLane east, int firstRow) {
        int row = firstRow;
        while (!isOrdinary(List.of(west, east), row, 3) || !rows.canClear(west.x + 1, row, row + 2) || !rows.canClear(east.x - 1, row, row + 2)) {
            row = nextRow(firstRow, row, List.of(west, east), 3);
        }
        rows.clear(west.x + 1, row, row + 2);
        rows.clear(east.x - 1, row, row + 2);
        for (int i = 0; i < 3; i++) {
            west.split(row + i);
            east.split(row + i);
        }
        site.beltTile(belt, new Tile(west.x, row), Direction.EAST);
        site.beltTile(belt, new Tile(west.x + 1, row), Direction.SOUTH);
        site.beltTile(belt, new Tile(east.x, row), Direction.WEST);
        site.beltTile(belt, new Tile(east.x - 1, row), Direction.SOUTH);
        mix(belt, west.x + 1, row + 1);
        site.beltTile(belt, new Tile(west.x + 1, row + 2), Direction.WEST);
        site.beltTile(belt, new Tile(west.x, row + 2), Direction.SOUTH);
        site.beltTile(belt, new Tile(east.x - 1, row + 2), Direction.EAST);
        site.beltTile(belt, new Tile(east.x, row + 2), Direction.SOUTH);
        return row + 3;
    }

    /** @return first row below the balancer */
    private int balanceGroup(Belt belt, List<BusLane> lanes, int firstRow) {
        int height = switch (lanes.size()) {
            case 2 -> 1;
            case 3 -> ROWS_FOR_THREE;
            default -> 8;
        };
        int row = firstRow;
        while (!isOrdinary(lanes, row, height)) {
            row = nextRow(firstRow, row, lanes, height);
        }
        for (BusLane lane : lanes) {
            for (int i = 0; i < height; i++) {
                lane.split(row + i);
            }
        }
        int x = lanes.getFirst().x;
        switch (lanes.size()) {
            case 2 -> mix(belt, x, row);
            case 3 -> {
                // Three belts cannot be divided evenly in a few steps, but every pair of rows leaves a quarter of the difference.
                for (int i = 0; i < height; i++) {
                    mix(belt, x + i % 2, row + i);
                    site.beltTile(belt, new Tile(x + 2 - i % 2 * 2, row + i), Direction.SOUTH);
                }
            }
            default -> balanceFour(belt, x, row);
        }
        return row + height;
    }

    private static int nextRow(int firstRow, int row, List<BusLane> lanes, int height) {
        if (row - firstRow >= MAX_SEARCH_ROWS || lanes.stream().anyMatch(l -> (long) row + height > l.end)) {
            throw new BusRoutingException("No room on the main bus for a balancer");
        }
        return row + 1;
    }

    private static boolean isOrdinary(List<BusLane> lanes, int firstRow, int height) {
        return lanes.stream().allMatch(l -> IntStream.range(firstRow, firstRow + height).allMatch(l::isOrdinary));
    }

    private void mix(Belt belt, int x, int row) {
        site.splitter(belt, new Tile(x, row), new Tile(x + 1, row), Direction.SOUTH, null);
    }

    /**
     * Neighbours are mixed, then the inner two and, above the inner belts that dive, the outer two. Each belt now has a
     * quarter of everything. The last two splitters let any two inputs fill any two outputs.
     */
    private void balanceFour(Belt belt, int x, int row) {
        mix(belt, x, row);
        mix(belt, x + 2, row);
        site.belt(belt, new Tile(x, row + 1), new Tile(x, row + 2));
        site.belt(belt, new Tile(x + 3, row + 1), new Tile(x + 3, row + 2));
        mix(belt, x + 1, row + 1);
        site.undergroundBelt(belt, new Tile(x + 1, row + 2), new Tile(x + 1, row + 6));
        site.undergroundBelt(belt, new Tile(x + 2, row + 2), new Tile(x + 2, row + 6));
        site.beltTile(belt, new Tile(x, row + 3), Direction.EAST);
        site.beltTile(belt, new Tile(x + 1, row + 3), Direction.SOUTH);
        site.beltTile(belt, new Tile(x + 3, row + 3), Direction.WEST);
        site.beltTile(belt, new Tile(x + 2, row + 3), Direction.SOUTH);
        mix(belt, x + 1, row + 4);
        site.beltTile(belt, new Tile(x + 1, row + 5), Direction.WEST);
        site.beltTile(belt, new Tile(x, row + 5), Direction.SOUTH);
        site.beltTile(belt, new Tile(x + 2, row + 5), Direction.EAST);
        site.beltTile(belt, new Tile(x + 3, row + 5), Direction.SOUTH);
        site.beltTile(belt, new Tile(x, row + 6), Direction.SOUTH);
        site.beltTile(belt, new Tile(x + 3, row + 6), Direction.SOUTH);
        mix(belt, x, row + 7);
        mix(belt, x + 2, row + 7);
    }
}
