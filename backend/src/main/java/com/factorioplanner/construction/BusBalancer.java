package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** Places splitters and underground belts that distribute one item across the main bus. */
final class BusBalancer {

    /** Bound the pairwise search for each layout candidate. Wider buses still use early placement. */
    private static final int MAX_REORDERED_LANES = 16;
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

    /** Mix the complete set of active lanes, including separate groups on the other side of a gap. */
    int balance(Belt belt, List<BusLane> lanes, int firstRow) {
        if (lanes.size() < 2) {
            return firstRow;
        }
        if (lanes.size() <= 4 && lanes.getLast().x - lanes.getFirst().x == lanes.size() - 1) {
            return balanceGroup(belt, lanes, firstRow);
        }
        // A switch depends only on the last switch on either of its two lanes. Independent
        // switches can use gaps in earlier stages. The crossing check still protects other lanes.
        int row = firstRow;
        var stages = BalancerNetwork.stages(lanes.size());
        var order = laneOrder(lanes, stages);
        for (List<BalancerNetwork.Pair> stage : stages) {
            for (BalancerNetwork.Pair pair : stage.stream().sorted(Comparator.comparingInt(BalancerNetwork.Pair::left)).toList()) {
                int a = order.get(pair.left()), b = order.get(pair.right());
                BusLane west = lanes.get(Math.min(a, b));
                BusLane east = lanes.get(Math.max(a, b));
                int ready = Math.max(firstRow, Math.max(west.freeRow(), east.freeRow()));
                row = Math.max(row, exchange(belt, west, east, ready));
            }
        }
        return row;
    }

    /** Assign logical wires to physical columns. Both ends use the same permutation, so no
     * extra crossings are needed and the network keeps its original connectivity. */
    private static List<Integer> laneOrder(List<BusLane> lanes, List<List<BalancerNetwork.Pair>> stages) {
        var order = new ArrayList<>(IntStream.range(0, lanes.size()).boxed().toList());
        if (lanes.size() > MAX_REORDERED_LANES) return order;
        var pairs = stages.stream().flatMap(List::stream).toList();
        int best = cost(lanes, pairs, order);
        for (int i = 0; i < order.size(); i++) {
            for (int j = i + 1; j < order.size(); j++) {
                Collections.swap(order, i, j);
                int candidate = cost(lanes, pairs, order);
                if (candidate < best) best = candidate;
                else Collections.swap(order, i, j);
            }
        }
        return order;
    }

    /** Adjacent lanes use only a splitter. Otherwise both approaches span the whole interval. */
    private static int cost(List<BusLane> lanes, List<BalancerNetwork.Pair> pairs, List<Integer> order) {
        int tiles = 0;
        for (var pair : pairs) {
            int span = Math.abs(lanes.get(order.get(pair.left())).x - lanes.get(order.get(pair.right())).x);
            if (span > 1) tiles += 2 * (span + 1);
        }
        return tiles;
    }

    /** Mix any two lanes, with the other lanes diving below the two horizontal belts for three rows. */
    private int exchange(Belt belt, BusLane west, BusLane east, int firstRow) {
        if (east.x == west.x + 1) {
            return balanceGroup(belt, List.of(west, east), firstRow);
        }
        List<BusLane> pair = List.of(west, east);
        int row = firstRow;
        while (!isOrdinary(pair, row, 3) || !canCross(west.x, east.x, row)) {
            row = nextRow(firstRow, row, pair, 3);
        }
        for (int x = west.x + 1; x < east.x; x++) {
            rows.clear(x, row, row + 2);
        }
        for (int i = 0; i < 3; i++) {
            west.split(row + i);
            east.split(row + i);
        }
        int middle = west.x + (east.x - west.x - 1) / 2;
        approach(belt, west.x, middle, row);
        approach(belt, east.x, middle + 1, row);
        mix(belt, middle, row + 1);
        approach(belt, middle, west.x, row + 2);
        approach(belt, middle + 1, east.x, row + 2);
        return row + 3;
    }

    private boolean canCross(int west, int east, int row) {
        return IntStream.range(west + 1, east).allMatch(x -> rows.canClear(x, row, row + 2));
    }

    /** Turn from one column to another, then continue south, without side-loading the receiving belt. */
    private void approach(Belt belt, int from, int to, int row) {
        int step = Integer.compare(to, from);
        for (int x = from; x != to; x += step) {
            site.beltTile(belt, new Tile(x, row), step > 0 ? Direction.EAST : Direction.WEST);
        }
        site.beltTile(belt, new Tile(to, row), Direction.SOUTH);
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
